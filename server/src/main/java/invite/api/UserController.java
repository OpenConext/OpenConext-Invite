package invite.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import crypto.KeyStore;
import invite.menu.AccessMenuClient;
import invite.config.Config;
import invite.exception.NotFoundException;
import invite.exception.UserRestrictionException;
import invite.logging.AccessLogger;
import invite.logging.Event;
import invite.manage.EntityType;
import invite.manage.Manage;
import invite.model.Application;
import invite.model.Authority;
import invite.model.Role;
import invite.model.RoleSummary;
import invite.model.User;
import invite.model.UserApplication;
import invite.model.UserRole;
import invite.model.UserRoles;
import invite.provision.Provisioning;
import invite.provision.ProvisioningService;
import invite.provision.graph.GraphClient;
import invite.repository.RemoteProvisionedUserRepository;
import invite.repository.RoleRepository;
import invite.repository.UserRepository;
import invite.security.UserPermissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.view.RedirectView;

import java.net.InetAddress;
import java.net.URLDecoder;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static invite.SwaggerOpenIdConfig.API_TOKENS_SCHEME_NAME;
import static invite.SwaggerOpenIdConfig.OPEN_ID_SCHEME_NAME;
import static invite.model.UserRoles.timeStampToInstant;

@RestController
@RequestMapping(value = {"/api/v1/users", "/api/external/v1/users"}, produces = MediaType.APPLICATION_JSON_VALUE)
@Transactional
@SecurityRequirement(name = OPEN_ID_SCHEME_NAME, scopes = {"openid"})
@EnableConfigurationProperties(Config.class)
@SecurityRequirement(name = API_TOKENS_SCHEME_NAME)
public class UserController {

    private static final Log LOG = LogFactory.getLog(UserController.class);

    private final Config config;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final Manage manage;
    private final ObjectMapper objectMapper;
    private final RemoteProvisionedUserRepository remoteProvisionedUserRepository;
    private final GraphClient graphClient;
    private final ProvisioningService provisioningService;
    private final AccessMenuClient accessMenuClient;

    @Autowired
    public UserController(Config config,
                          UserRepository userRepository,
                          RoleRepository roleRepository,
                          Manage manage,
                          ObjectMapper objectMapper,
                          RemoteProvisionedUserRepository remoteProvisionedUserRepository,
                          KeyStore keyStore,
                          @Value("${config.eduid-idp-schac-home-organization}") String eduidIdpSchacHomeOrganization,
                          @Value("${config.server-url}") String serverBaseURL,
                          @Value("${voot.group_urn_domain}") String groupUrnPrefix,
                          @Value("${feature.enable-auto-pdp-policy:false}") boolean autoPdpPolicy,
                          ProvisioningService provisioningService,
                          AccessMenuClient accessMenuClient) {
        this.accessMenuClient = accessMenuClient;
        this.roleRepository = roleRepository;
        this.provisioningService = provisioningService;
        this.config = config.withGroupUrnPrefix(groupUrnPrefix).withAutoPdpPolicy(autoPdpPolicy);
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.manage = manage;
        this.remoteProvisionedUserRepository = remoteProvisionedUserRepository;
        this.graphClient = new GraphClient(serverBaseURL, eduidIdpSchacHomeOrganization, keyStore, objectMapper);
    }

    @GetMapping("config")
    @Operation(summary = "Get user configuration", description = "Get configuration information and authentication status for the current user session")
    public ResponseEntity<Config> config(User user,
                                         @RequestParam(value = "guest", required = false, defaultValue = "false") boolean guest) {
        LOG.debug("GET /config");
        Config result = new Config(this.config);
        result
                .withAuthenticated(user != null && user.getId() != null)
                .withName(user != null ? user.getName() : null);
        if (user != null && user.getId() == null) {
            verifyMissingAttributes(user, result, guest);
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("me")
    @Operation(summary = "Get current authenticated user", description = "Retrieve user details and roles for the currently authenticated user")
    @Transactional(readOnly = true)
    public ResponseEntity<User> me(@Parameter(hidden = true) User user) {
        LOG.debug(String.format("/me for user %s", user.getEduPersonPrincipalName()));

        List<Role> roles = user.getUserRoles().stream().map(UserRole::getRole).toList();
        manage.addManageMetaData(roles);
        manage.addManageMetaData(user.getUserApplications());

        return ResponseEntity.ok(user);
    }

    @GetMapping("menu")
    @Operation(summary = "Get the menu of the current user", description = "Retrieve the menu model (the names of the menu items the user is allowed to see, the organizations and the current organization) of the SURF Access shell. SURF Access decides which items are visible")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ResponseEntity<Map<String, Object>> menu(@Parameter(hidden = true) User user,
                                                    @RequestParam(value = "organizationId", required = false) String organizationId) {
        LOG.debug(String.format("/menu for user %s", user.getEduPersonPrincipalName()));

        if (!config.isAccessMenuEnabled()) {
            //Invite without SURF Access: Access is never called
            return ResponseEntity.ok(AccessMenuClient.disabled());
        }
        //The sub is taken from the authenticated user, never from the request. If Access is not available we fall back to Invite only
        return ResponseEntity.ok(accessMenuClient.menu(user.getSub(), organizationId, user.getOrganizationGUID()));
    }

    @GetMapping("access-organizations")
    @Operation(summary = "Get the organizations of the roles the current user manages",
            description = "Retrieve the institutions (identity providers) of the roles the current user is inviter, manager or application manager of, with the number of those roles. Used to suggest an organization when the user is not known in SURF Access")
    @Transactional(readOnly = true)
    public ResponseEntity<List<Map<String, Object>>> accessOrganizations(@Parameter(hidden = true) User user) {
        LOG.debug(String.format("/access-organizations for user %s", user.getEduPersonPrincipalName()));

        Map<String, Long> roleCountPerOrganizationGUID = user.getUserRoles().stream()
                .filter(userRole -> !userRole.isExpired())
                .filter(userRole -> userRole.getAuthority().hasEqualOrHigherRights(Authority.INVITER))
                .map(UserRole::getRole)
                .filter(role -> StringUtils.hasText(role.getOrganizationGUID()))
                .collect(Collectors.groupingBy(Role::getOrganizationGUID, TreeMap::new, Collectors.counting()));
        //Role-creators (users with UserApplications) are not necessarily a member of roles. For them the organizations
        //are the institutions (coin:institution_guid) of the applications - SP / RP - they are linked to in Manage
        if (!user.getUserApplications().isEmpty()) {
            Map<EntityType, List<String>> manageIdentifiersByType = user.getUserApplications().stream()
                    .map(UserApplication::getApplication)
                    .collect(Collectors.groupingBy(Application::getManageType,
                            Collectors.mapping(Application::getManageId, Collectors.toList())));
            manageIdentifiersByType.forEach((type, ids) -> manage.providersByIdIn(type, ids).stream()
                    .map(provider -> (String) provider.get("institutionGuid"))
                    .filter(StringUtils::hasText)
                    .forEach(guid -> roleCountPerOrganizationGUID.putIfAbsent(guid, 0L)));
        }
        if (StringUtils.hasText(user.getOrganizationGUID())) {
            roleCountPerOrganizationGUID.putIfAbsent(user.getOrganizationGUID(), 0L);
        }
        List<Map<String, Object>> organizations = roleCountPerOrganizationGUID.entrySet().stream()
                .flatMap(entry -> manage.identityProvidersByInstitutionalGUID(entry.getKey()).stream()
                        .map(identityProvider -> {
                            //Can't use Map.of as values can be null
                            Map<String, Object> organization = new HashMap<>();
                            organization.put("organizationGUID", entry.getKey());
                            organization.put("manageIdentifier", identityProvider.get("_id"));
                            organization.put("name:en", identityProvider.get("name:en"));
                            organization.put("name:nl", identityProvider.get("name:nl"));
                            organization.put("logo", identityProvider.get("logo"));
                            organization.put("roleCount", entry.getValue());
                            return organization;
                        }))
                .toList();
        return ResponseEntity.ok(organizations);
    }

    @GetMapping("institutionAdmins")
    @Operation(summary = "Get institution admins", description = "Retrieve list of institution admins for the current user's organization")
    @Transactional(readOnly = true)
    public ResponseEntity<List<Map<String, Object>>> institutionAdmins(@Parameter(hidden = true) User user,
                                                                       @RequestParam(value = "includeMe", required = false, defaultValue = "false") boolean includeMe) {
        LOG.debug(String.format("/institutionAdmins for user %s", user.getEduPersonPrincipalName()));

        UserPermissions.assertAuthority(user, Authority.INSTITUTION_ADMIN);
        Long id = includeMe ? -1L : user.getId();
        List<Map<String, Object>> users = userRepository.findInstitutionAdminsPerOrganizationGUID(id, user.getOrganizationGUID());

        return ResponseEntity.ok(users);
    }

    @GetMapping("applicationManagers")
    @Operation(summary = "Get application managers", description = "Retrieve list of application managers for the current user's organization")
    @Transactional(readOnly = true)
    public ResponseEntity<List<Map<String, Object>>> applicationManagers(@Parameter(hidden = true) User user) {
        LOG.debug(String.format("/applicationManagers for user %s", user.getEduPersonPrincipalName()));

        UserPermissions.assertAuthority(user, Authority.INSTITUTION_ADMIN);
        List<Map<String, Object>> users = userRepository.findApplicationManagersPerOrganizationGUID(user.getOrganizationGUID());

        return ResponseEntity.ok(users);
    }

    @GetMapping("other/{id}")
    @Operation(summary = "Get user details by ID", description = "Retrieve details and roles for a specific user by their ID")
    @Transactional(readOnly = true)
    public ResponseEntity<User> details(@PathVariable("id") Long id, @Parameter(hidden = true) User user) {
        LOG.debug(String.format("/other/%s for user %s", id, user.getEduPersonPrincipalName()));

        User other = userRepository.findDetailsById(id).orElseThrow(() -> new NotFoundException("User not found"));
        other.setCrmOrganisation(other.getOrganisation());
        List<Role> roles = other.getUserRoles().stream().map(UserRole::getRole).toList();
        manage.addManageMetaData(roles);
        manage.addManageMetaData(other.getUserApplications());
        if (!user.isSuperUser()) {
            UserPermissions.assertInstitutionAdmin(user);
            //We need to ensure the institution admin has access to at least one of the roles
            boolean allowedByManage = roles.stream().anyMatch(role -> user.getOrganizationGUID().equals(role.getOrganizationGUID()));
            if (!allowedByManage) {
                throw new UserRestrictionException(String.format("User %s has no access to role %s",
                        user.getEmail(), roles.stream().map(Role::getName).collect(Collectors.joining(", "))));
            }
        }
        return ResponseEntity.ok(other);
    }

    @GetMapping("search")
    @Operation(summary = "Search users", description = "Search and paginate all users (super user only)")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<Map<String, Object>>> search(@Parameter(hidden = true) User user,
                                                            @RequestParam(value = "force", required = false, defaultValue = "true") boolean force,
                                                            @RequestParam(value = "query", required = false, defaultValue = "") String query,
                                                            @RequestParam(value = "pageNumber", required = false, defaultValue = "0") int pageNumber,
                                                            @RequestParam(value = "pageSize", required = false, defaultValue = "10") int pageSize,
                                                            @RequestParam(value = "sort", required = false, defaultValue = "name") String sort,
                                                            @RequestParam(value = "sortDirection", required = false, defaultValue = "ASC") String sortDirection) {
        LOG.debug(String.format("/search for user %s", user.getEduPersonPrincipalName()));

        UserPermissions.assertSuperUser(user);
        Pageable pageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.fromString(sortDirection), sort));

        boolean queryHasText = StringUtils.hasText(query);
        query = queryHasText ? URLDecoder.decode(query, Charset.defaultCharset()) : query;
        String parsedQuery = queryHasText ? FullSearchQueryParser.parse(query) : "";
        boolean noSearchTokens = parsedQuery.equals("*");
        Page<Map<String, Object>> usersPage;
        if (queryHasText && !noSearchTokens) {
            usersPage = userRepository.searchByPageWithKeyword(parsedQuery, pageable);
        } else if (noSearchTokens) {
            //Rare condition if users search on kb.nl, at@ex where all the parsed tokens are < 3 characters
            query = query.toUpperCase() + "%";
            usersPage = userRepository.searchByPageWithStrictMode(query, pageable);
        } else {
            usersPage = userRepository.searchByPage(pageable);
        }
        return ResponseEntity.ok(usersPage);
    }

    @GetMapping("search-by-application")
    @Operation(summary = "Search users by application", description = "Search and paginate users and their roles within the institution admin's organization")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<UserRoles>> searchByApplication(@Parameter(hidden = true) User user,
                                                               @RequestParam(value = "query", required = false, defaultValue = "") String query,
                                                               @RequestParam(value = "pageNumber", required = false, defaultValue = "0") int pageNumber,
                                                               @RequestParam(value = "pageSize", required = false, defaultValue = "10") int pageSize,
                                                               @RequestParam(value = "sort", required = false, defaultValue = "name") String sort,
                                                               @RequestParam(value = "sortDirection", required = false, defaultValue = "ASC") String sortDirection) {
        LOG.debug(String.format("/searchByApplication for user %s and query %s", user.getEduPersonPrincipalName(), query));

        UserPermissions.assertInstitutionAdmin(user);
        Pageable pageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.fromString(sortDirection), sort));
        boolean queryHasText = StringUtils.hasText(query);
        query = queryHasText ? URLDecoder.decode(query, Charset.defaultCharset()) : query;
        String parsedQuery = queryHasText ? FullSearchQueryParser.parse(query) : "";
        Page<Map<String, Object>> usersPage;
        String organizationGUID = user.getOrganizationGUID();
        boolean noSearchTokens = parsedQuery.equals("*");
        if (queryHasText && !noSearchTokens) {
            usersPage = userRepository.searchByPageRoleUsersWithKeyWord(organizationGUID, parsedQuery, pageable);
        } else if (noSearchTokens) {
            //Rare condition if users search on kb.nl, at@ex where all the parsed tokens are < 3 characters
            query = query.toUpperCase() + "%";
            usersPage = userRepository.searchByPageRoleUsersWithStrictSearch(organizationGUID, query, pageable);
        } else {
            usersPage = userRepository.searchByPageRoleUsers(organizationGUID, pageable);
        }
        List<Long> userIdentifiers = usersPage.getContent().stream().map(m -> (Long) m.get("id")).toList();
        List<Map<String, Object>> userRoles = userRepository.findUserRoles(userIdentifiers);
        List<UserRoles> userRoleList = this.userRoleFromQuery(usersPage, userRoles);
        return Pagination.of(usersPage, userRoleList);
    }

    @GetMapping("login")
    @Operation(summary = "User login redirect", description = "Redirect user to client or welcome application login flow")
    public View login(@RequestParam(value = "app", required = false, defaultValue = "client") String app) {
        LOG.debug(String.format("/login for app: %s", app));
        return new RedirectView(app.equals("client") ? config.getClientUrl() : config.getWelcomeUrl(), false);
    }

    @GetMapping("logout")
    @Operation(summary = "User logout", description = "Clear authentication session and log out current user")
    public ResponseEntity<Map<String, Integer>> logout(HttpServletRequest request,
                                                       @Parameter(hidden = true) Authentication authentication) {
        LOG.debug("/logout");
        if (authentication instanceof OAuth2AuthenticationToken authenticationToken) {
            String sub = authenticationToken.getPrincipal().getAttribute("sub");
            AccessLogger.authentication(LOG, Event.Logout, sub);
        }
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return Results.okResult();
    }

    @GetMapping("ms-accept-return/{manageId}/{userId}")
    @Operation(summary = "Microsoft invitation accept return", description = "Handle callback redirect after Microsoft graph invitation acceptance")
    public View msAcceptReturn(@PathVariable("manageId") String manageId,
                               @PathVariable("userId") Long userId,
                               @Parameter(hidden = true) User user) {
        //The callback is only valid for the user that has accepted the invitation, therefore no difference for unknown users
        if (user == null || !Objects.equals(user.getId(), userId)) {
            throw new UserRestrictionException("Not allowed to return from MS accept for a different user");
        }

        LOG.info(String.format("Return from MS accept. User %s", user.getEduPersonPrincipalName()));

        remoteProvisionedUserRepository
                .findByManageProvisioningIdAndUser(manageId, user)
                .ifPresent(remoteProvisionedUser -> {
                    Provisioning provisioning = new Provisioning(manage.providerById(EntityType.PROVISIONING, manageId));
                    graphClient.updateUserRequest(user, provisioning, remoteProvisionedUser.getRemoteIdentifier());
                });
        //The invitation is already accepted, therefore the hash of the invitation is never part of the redirect
        return new RedirectView(config.getWelcomeUrl() + "/profile");
    }

    @DeleteMapping("/{userId}")
    @Operation(summary = "Delete a user", description = "Delete an existing user by ID (super user only)")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "User deleted successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "404", description = "User not found")
    })
    public ResponseEntity<Void> delete(@PathVariable("userId") Long userId, @Parameter(hidden = true) User user) {
        User other = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));

        LOG.debug(String.format("DELETE /users for user %s by %s",
                other.getEduPersonPrincipalName(), user.getEduPersonPrincipalName()));
        UserPermissions.assertSuperUser(user);

        this.provisioningService.deleteUserRequest(user);

        userRepository.delete(other);
        return Results.deleteResult();
    }

    @PutMapping("/removeInstitutionAdmin/{userId}")
    @Operation(summary = "Remove institution admin rights", description = "Remove institution admin status from an invited user")
    public ResponseEntity<Map<String, Integer>> removeInstitutionAdmin(@PathVariable("userId") Long userId, @Parameter(hidden = true) User user) {
        User other = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));

        LOG.debug(String.format("removeInstitutionAdmin for user %s by %s",
                other.getEduPersonPrincipalName(), user.getEduPersonPrincipalName()));
        UserPermissions.assertInstitutionAdmin(user);
        if (!other.isInstitutionAdminByInvite()) {
            throw new UserRestrictionException("Not allowed to removeInstitutionAdmin that are not invited");
        }
        if (!Objects.equals(user.getOrganizationGUID(), other.getOrganizationGUID())) {
            throw new UserRestrictionException("Not allowed to removeInstitutionAdmin from different institution");
        }
        other.setInstitutionAdmin(false);
        other.setOrganizationGUID(null);
        other.setInstitutionAdminByInvite(false);

        userRepository.save(other);
        return Results.okResult();
    }

    @PutMapping("/removeApplicationManager/{userId}")
    @Operation(summary = "Remove application manager rights", description = "Clear application manager applications for a user. Institution admins only clear the applications of their own institution")
    public ResponseEntity<Map<String, Integer>> removeApplicationManager(@PathVariable("userId") Long userId,
                                                                         @Parameter(hidden = true) User user) {
        User other = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));

        LOG.debug(String.format("removeApplicationManager for user %s by %s",
                other.getEduPersonPrincipalName(), user.getEduPersonPrincipalName()));
        UserPermissions.assertInstitutionAdmin(user);
        Set<UserApplication> userApplications = other.getUserApplications();
        if (user.isSuperUser()) {
            userApplications.clear();
        } else if (!userApplications.isEmpty()) {
            //An institution admin may only revoke application manager rights for applications of the own institution
            Set<Application> ownedApplications = applicationsOwnedByInstitution(user.getOrganizationGUID(), userApplications);
            boolean removed = userApplications.removeIf(userApplication -> ownedApplications.contains(userApplication.getApplication()));
            if (!removed) {
                throw new UserRestrictionException("Not allowed to removeApplicationManager for applications of a different institution");
            }
        }

        userRepository.save(other);
        return Results.okResult();
    }

    private Set<Application> applicationsOwnedByInstitution(String organizationGUID, Set<UserApplication> userApplications) {
        Map<EntityType, List<String>> manageIdentifiersByType = userApplications.stream()
                .map(UserApplication::getApplication)
                .collect(Collectors.groupingBy(Application::getManageType,
                        Collectors.mapping(Application::getManageId, Collectors.toList())));
        //Applications that are unknown in Manage are not owned by any institution
        return manageIdentifiersByType.entrySet().stream()
                .flatMap(entry -> manage.providersByIdIn(entry.getKey(), entry.getValue()).stream()
                        .filter(provider -> organizationGUID.equals(provider.get("institutionGuid")))
                        .map(provider -> new Application((String) provider.get("id"), entry.getKey())))
                .collect(Collectors.toSet());
    }

    @GetMapping("/institution-admins/{roleId}")
    @Operation(summary = "Get institution admins by role", description = "Retrieve institution admins associated with a specific role")
    @Transactional(readOnly = true)
    public ResponseEntity<List<User>> institutionAdminsbyRole(@PathVariable Long roleId,
                                                              @Parameter(hidden = true) User user) {
        LOG.debug(String.format("GET institution-admins/%s for user %s", roleId, user.getEduPersonPrincipalName()));

        Role role = roleRepository.findById(roleId).orElseThrow(() -> new NotFoundException("Role not found"));

        User userFromDB = userRepository.findById(user.getId()).orElseThrow(() -> new NotFoundException("User not found"));
        UserPermissions.assertRoleAccess(userFromDB, role, Authority.INVITER);

        List<User> users = userRepository.findInstitutionAdminsPerRole(role.getId());

        return ResponseEntity.ok(users);
    }

    @PostMapping("error")
    @Operation(summary = "Log frontend error", description = "Log client-side error payload on the server")
    public ResponseEntity<Map<String, Integer>> error(@RequestBody Map<String, Object> payload,
                                                      @Parameter(hidden = true) User user) throws
            JsonProcessingException, UnknownHostException {
        payload.put("dateTime", new SimpleDateFormat("yyyy-MM-dd hh:mm:ss").format(new Date()));
        payload.put("machine", InetAddress.getLocalHost().getHostName());
        payload.put("user", user.getEmail());
        String msg = objectMapper.writeValueAsString(payload);
        LOG.error(msg, new IllegalArgumentException(msg));
        return Results.createResult();
    }

    private void verifyMissingAttributes(User user, Config result, boolean guest) {
        List<String> missingAttributes = new ArrayList<>();
        if (!StringUtils.hasText(user.getSub())) {
            missingAttributes.add("sub");
        }
        if (!StringUtils.hasText(user.getEmail())) {
            missingAttributes.add("email");
        }
        if (!StringUtils.hasText(user.getSchacHomeOrganization())) {
            missingAttributes.add("schacHomeOrganization");
        }
        if (guest && !StringUtils.hasText(user.getFamilyName())) {
            missingAttributes.add("familyName");
        }
        if (guest && !StringUtils.hasText(user.getGivenName())) {
            missingAttributes.add("givenName");
        }
        if (!missingAttributes.isEmpty()) {
            result.withMissingAttributes(missingAttributes);
        }
    }

    //See UserRepository#
    private List<UserRoles> userRoleFromQuery(Page<Map<String, Object>> usersPage, List<Map<String, Object>> userRoles) {
        List<UserRoles> userRoleList = usersPage.getContent().stream().map(UserRoles::new).toList();
        //Now add all applications, note that we need to preserve ordering of the roles
        Map<Long, List<Map<String, Object>>> userRolesGroupedByUser =
                userRoles.stream().collect(Collectors.groupingBy(m -> (Long) m.get("user_id")));

        userRoleList.forEach(userRole -> {
            //Find all userRoles with this user id
            List<RoleSummary> roleSummaries = userRolesGroupedByUser.get(userRole.getId()).stream()
                    .map(m -> new RoleSummary(
                            (Long) m.get("id"),
                            (String) m.get("name"),
                            (String) m.get("authority"),
                            timeStampToInstant(m, "end_date")
                    ))
                    .toList();
            userRole.setRoleSummaries(roleSummaries);
        });
        return userRoleList;
    }


}
