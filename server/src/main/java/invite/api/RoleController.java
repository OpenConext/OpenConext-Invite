package invite.api;

import invite.config.Config;
import invite.exception.NotFoundException;
import invite.exception.UserRestrictionException;
import invite.logging.AccessLogger;
import invite.logging.Event;
import invite.manage.EntityType;
import invite.manage.Manage;
import invite.manage.PolicyService;
import invite.model.Application;
import invite.model.ApplicationUsage;
import invite.model.Authority;
import invite.model.Role;
import invite.model.RoleOption;
import invite.model.RoleRequest;
import invite.model.User;
import invite.model.UserApplication;
import invite.model.UserRole;
import invite.provision.ProvisioningService;
import invite.provision.scim.GroupURN;
import invite.repository.ApplicationRepository;
import invite.repository.ApplicationUsageRepository;
import invite.repository.RoleRepository;
import invite.repository.UserRepository;
import invite.repository.UserRoleRepository;
import invite.security.UserPermissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.Getter;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.Serializable;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.sql.SQLTransactionRollbackException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static invite.SwaggerOpenIdConfig.API_TOKENS_SCHEME_NAME;
import static invite.SwaggerOpenIdConfig.OPEN_ID_SCHEME_NAME;

@RestController
@RequestMapping(value = {
        "/api/v1/roles",
        "/api/external/v1/roles"},
        produces = MediaType.APPLICATION_JSON_VALUE)
@Transactional
@SecurityRequirement(name = OPEN_ID_SCHEME_NAME, scopes = {"openid"})
@SecurityRequirement(name = API_TOKENS_SCHEME_NAME)
@EnableConfigurationProperties(Config.class)
public class RoleController implements ApplicationResource {
    private static final Log LOG = LogFactory.getLog(RoleController.class);

    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    @Getter
    private final ApplicationRepository applicationRepository;
    @Getter
    private final ApplicationUsageRepository applicationUsageRepository;
    private final Manage manage;
    private final ProvisioningService provisioningService;
    private final RoleOperations roleOperations;
    private final String groupUrnPrefix;
    private final UserRepository userRepository;
    private final PolicyService policyService;

    public RoleController(RoleRepository roleRepository,
                          UserRoleRepository userRoleRepository,
                          ApplicationRepository applicationRepository,
                          ApplicationUsageRepository applicationUsageRepository,
                          Manage manage,
                          ProvisioningService provisioningService,
                          @Value("${voot.group_urn_domain}") String groupUrnPrefix,
                          UserRepository userRepository,
                          PolicyService policyService) {
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.applicationRepository = applicationRepository;
        this.applicationUsageRepository = applicationUsageRepository;
        this.manage = manage;
        this.provisioningService = provisioningService;
        this.roleOperations = new RoleOperations(this);
        this.groupUrnPrefix = groupUrnPrefix;
        this.userRepository = userRepository;
        this.policyService = policyService;
    }

    @GetMapping("")
    @Operation(summary = "Get roles by application", description = "Search and paginate roles accessible to the authenticated user")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<Role>> rolesByApplication(@Parameter(hidden = true) User user,
                                                         @RequestParam(value = "force", required = false, defaultValue = "true") boolean force,
                                                         @RequestParam(value = "query", required = false, defaultValue = "") String query,
                                                         @RequestParam(value = "pageNumber", required = false, defaultValue = "0") int pageNumber,
                                                         @RequestParam(value = "pageSize", required = false, defaultValue = "10") int pageSize,
                                                         @RequestParam(value = "sort", required = false, defaultValue = "name") String sort,
                                                         @RequestParam(value = "sortDirection", required = false, defaultValue = "ASC") String sortDirection) {
        LOG.debug(String.format("/roles for user %s", user.getEduPersonPrincipalName()));
        Page<Role> rolesPage;
        if (user.isSuperUser()) {
            if (force) {
                Pageable pageable = PageRequest.of(0, Integer.MAX_VALUE);
                rolesPage = roleRepository.searchByPage(pageable);
            } else {
                Pageable pageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.fromString(sortDirection), sort));
                boolean queryHasText = StringUtils.hasText(query);
                query = queryHasText ? URLDecoder.decode(query, Charset.defaultCharset()) : query;
                String parsedQuery = queryHasText ? FullSearchQueryParser.parse(query) : "";
                boolean noSearchTokens = parsedQuery.equals("*");
                if (queryHasText && !noSearchTokens) {
                    rolesPage = roleRepository.searchByPageWithKeyword(parsedQuery, pageable);
                } else if (noSearchTokens) {
                    //Rare condition if users search on kb.nl, at@ex where all the parsed tokens are < 3 characters
                    query = query.toUpperCase() + "%";
                    rolesPage = roleRepository.searchByPageWithStrictSearch(query, pageable);
                } else {
                    rolesPage = roleRepository.searchByPage(pageable);
                }
            }
        } else {
            UserPermissions.assertApplicationManager(user);
            Pageable pageable = PageRequest.of(0, Integer.MAX_VALUE);
            if (user.isInstitutionAdmin()) {
                rolesPage = roleRepository.searchByPageAndOrganizationGUID(user.getOrganizationGUID(), pageable);
            } else {
                List<String> manageIdentifiers = user.getUserApplications().stream()
                        .map(userApplication -> userApplication.getApplication().getManageId())
                        .toList();
                List<Role> roles = roleRepository.findByApplicationUsagesApplicationManageIdIn(manageIdentifiers);
                rolesPage = new PageImpl<>(roles, pageable, roles.size());
            }
        }
        List<Long> roleIdentifiers = rolesPage.getContent().stream().map(role -> role.getId()).toList();
        List<Map<String, Object>> applications = roleRepository.findApplications(roleIdentifiers);
        List<Role> roles = manage.addManageMetaData(this.roleFromQuery(rolesPage, applications));
        return Pagination.of(rolesPage, roles);
    }

    @GetMapping("/options")
    @Operation(summary = "Get role options",
            description = "Retrieve a lightweight list of roles accessible to the authenticated user, without data from Manage")
    @Transactional(readOnly = true)
    public ResponseEntity<List<RoleOption>> roleOptions(@Parameter(hidden = true) User user) {
        LOG.debug(String.format("/roles/options for user %s", user.getEduPersonPrincipalName()));
        if (user.isSuperUser()) {
            return ResponseEntity.ok(roleRepository.findAllRoleOptions());
        }
        UserPermissions.assertApplicationManager(user);
        if (user.isInstitutionAdmin()) {
            return ResponseEntity.ok(roleRepository.findRoleOptionsByOrganizationGUID(user.getOrganizationGUID()));
        }
        List<String> manageIdentifiers = user.getUserApplications().stream()
                .map(userApplication -> userApplication.getApplication().getManageId())
                .toList();
        return ResponseEntity.ok(roleRepository.findRoleOptionsByManageIdIn(manageIdentifiers));
    }

    @GetMapping("{id}")
    @Operation(summary = "Get role by ID", description = "Retrieve role details by its unique identifier")
    @Transactional(readOnly = true)
    public ResponseEntity<Role> role(@PathVariable("id") Long id, @Parameter(hidden = true) User user) {
        LOG.debug(String.format("/role/%s for user %s", id, user.getEduPersonPrincipalName()));

        User userFromDB = userRepository.getReferenceById(user.getId());
        Role role = roleRepository.findById(id).orElseThrow(() -> new NotFoundException("Role not found"));

        UserPermissions.assertRoleAccess(userFromDB, role, Authority.INVITER);
        manage.addManageMetaData(List.of(role));
        policyService.addPolicySummaries(role);
        return ResponseEntity.ok(role);
    }

    @GetMapping("/urn/{urn}")
    @Operation(summary = "Get role by URN", description = "Retrieve role details by its URN")
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, ? extends Serializable>> roleByUrn(@PathVariable("urn") String urn, @Parameter(hidden = true) User user) {
        LOG.debug(String.format("/roleByUrn/%s for user %s", urn, user.getEduPersonPrincipalName()));

        User userFromDB = userRepository.getReferenceById(user.getId());
        Role role = roleRepository.findByUrn(urn).orElseThrow(() -> new NotFoundException("Role not found"));

        UserPermissions.assertRoleAccess(userFromDB, role, Authority.INVITER);

        return ResponseEntity.ok(Map.of(
                "id", role.getId(),
                "name", role.getName(),
                "short_name", role.getShortName(),
                "description", role.getDescription()
        ));
    }

    @GetMapping("/application/{manageId}")
    @Operation(summary = "Get roles by application manage ID", description = "Retrieve all roles associated with a specific application manage ID")
    @Transactional(readOnly = true)
    public ResponseEntity<List<Role>> rolesPerApplicationId(@PathVariable("manageId") String manageId, @Parameter(hidden = true) User user) {
        LOG.debug(String.format("/rolesPerApplicationId for user %s", user.getEduPersonPrincipalName()));

        UserPermissions.assertAuthority(user, Authority.APPLICATION_MANAGER);
        List<Role> roles;
        if (user.isSuperUser()) {
            roles = roleRepository.findByApplicationUsagesApplicationManageId(manageId);
        } else if (user.isInstitutionAdmin()) {
            List<Map<String, Object>> applications = user.getApplications();
            Set<String> applicationManageIdentifiers = applications.stream().map(m -> (String) m.get("id")).collect(Collectors.toSet());
            assertRoleAccess(manageId, user, applicationManageIdentifiers);
            roles = roleRepository.findByOrganizationGUIDAndApplicationUsagesApplicationManageId(user.getOrganizationGUID(), manageId);
        } else {
            //Application manager
            Set<UserApplication> userApplications = user.getUserApplications();
            Set<String> applicationManageIdentifiers = userApplications.stream()
                    .map(userApplication -> userApplication.getApplication().getManageId()).collect(Collectors.toSet());
            assertRoleAccess(manageId, user, applicationManageIdentifiers);
            roles = roleRepository.findByApplicationUsagesApplicationManageId(manageId);

        }
        return ResponseEntity.ok(manage.addManageMetaData(roles));
    }

    private void assertRoleAccess(@PathVariable("manageId") String manageId, @Parameter(hidden = true) User user, Set<String> applicationManageIdentifiers) {
        Set<String> roleManageIdentifiers = user.getUserRoles().stream()
                .filter(userRole -> !userRole.isExpired())
                //If the user has a userRole as Inviter, then we must exclude those
                .filter(userRole -> userRole.getAuthority().hasEqualOrHigherRights(Authority.MANAGER))
                .map(userRole -> userRole.getRole().applicationsUsed())
                .flatMap(Collection::stream)
                .map(Application::getManageId)
                .collect(Collectors.toSet());
        applicationManageIdentifiers.addAll(roleManageIdentifiers);
        if (!applicationManageIdentifiers.contains(manageId)) {
            throw new UserRestrictionException(String.format("User %s has no access to manageID %s", user.getEmail(), manageId));
        }
    }

    @PostMapping("")
    @Operation(summary = "Create a new role", description = "Create a new role with associated applications and permissions")
    public ResponseEntity<Role> newRole(@Validated @RequestBody RoleRequest roleRequest,
                                        @Parameter(hidden = true) User user) {
        LOG.debug(String.format("POST /roles/ for user %s", user.getEduPersonPrincipalName()));

        //For super_users we require an organization GUID from the input form
        if (user.isSuperUser() && !StringUtils.hasText(roleRequest.getOrganizationGUID())) {
            throw new UserRestrictionException("Super users must specify an organizationGUID");
        }

        Role role = new Role(roleRequest);
        role.setOrganizationGUID(user.isSuperUser() ? roleRequest.getOrganizationGUID() : user.getOrganizationGUID());
        role.setShortName(GroupURN.sanitizeRoleShortName(roleRequest.getName()));
        role.setIdentifier(UUID.randomUUID().toString());
        role.setUrn(GroupURN.urnFromRole(this.groupUrnPrefix, role));

        LOG.debug(String.format("New role '%s' by user %s", role.getName(), user.getName()));

        return saveOrUpdate(role, user);
    }

    @PutMapping("")
    @Operation(summary = "Update an existing role", description = "Update role name, description, and application usages")
    @Retryable(
            retryFor = {SQLTransactionRollbackException.class},
            maxAttempts = 3,
            backoff = @Backoff(delay = 1000)
    )
    public ResponseEntity<Role> updateRole(@Validated @RequestBody Role role,
                                           @Parameter(hidden = true) User user) {
        LOG.debug(String.format("PUT /roles/ for user %s", user.getEduPersonPrincipalName()));

        User userFromDB = userRepository.getReferenceById(user.getId());
        //Authorize against the role in the DB, never against client-supplied fields
        Role persistedRole = roleRepository.findById(role.getId()).orElseThrow(() -> new NotFoundException("Role not found"));
        UserPermissions.assertRoleAccess(userFromDB, persistedRole, Authority.MANAGER);

        LOG.debug(String.format("Update role '%s' by user %s", role.getName(), user.getEduPersonPrincipalName()));
        return saveOrUpdate(role, user);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a role", description = "Delete an existing role by ID and clean up associated group requests")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Role deleted successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "404", description = "Role not found")
    })
    public ResponseEntity<Void> deleteRole(@PathVariable("id") Long id,
                                           @Parameter(hidden = true) User user) {
        Role role = roleRepository.findById(id).orElseThrow(() -> new NotFoundException("Role not found"));

        List<UserRole> userRoles = this.userRoleRepository.findByRole(role);
        if (!userRoles.isEmpty() && !user.isSuperUser()) {
            throw new UserRestrictionException(
                    String.format("User %s is not allowed to delete role %s when there are still %s userRoles",
                            user.getEmail(),
                            role.getName(),
                            userRoles.size()));
        }

        LOG.debug(String.format("Delete role %s by user %s", role.getName(), user.getEduPersonPrincipalName()));

        manage.addManageMetaData(List.of(role));
        boolean isApplicationManager = UserPermissions.assertApplicationManager(user, List.of(role));

        if (!user.isSuperUser() && !isApplicationManager &&
                !Objects.equals(user.getOrganizationGUID(), role.getOrganizationGUID())) {
            throw new UserRestrictionException(String.format("Non super user %s not allowd to delete role %s",
                    user.getEmail(), role.getName()));
        }

        provisioningService.deleteGroupRequest(role);
        provisioningService.deleteUserRequest(role);
        policyService.removeRoleFromPolicies(role, role.applicationsUsed());
        roleRepository.deleteRoleById(role.getId());

        AccessLogger.role(LOG, Event.Deleted, user, role);
        return Results.deleteResult();
    }

    private ResponseEntity<Role> saveOrUpdate(Role role, User user) {
        roleOperations.assertValidRole(role);
        roleOperations.setDefaultsValidRole(role);

        manage.addManageMetaData(List.of(role));

        boolean isNew = role.getId() == null;
        List<String> previousApplicationIdentifiers = new ArrayList<>();
        Role previousRole = isNew ? null :
                roleRepository.findById(role.getId()).orElseThrow(() -> new NotFoundException("Role not found"));
        if (!isNew) {
            //We don't allow shortName, identifier, URN, CRM or audit changes after creation. Must be done before any of these are evaluated
            role.copyImmutableAttributes(previousRole);
        }
        List<Application> previousApplications = new ArrayList<>();
        Optional<UserRole> optionalUserRole = user.userRoleForRole(role)
                .filter(userRole -> !userRole.isExpired());
        boolean immutableApplicationUsages = (!user.isSuperUser() &&
                optionalUserRole.isPresent() && optionalUserRole.get().getAuthority().equals(Authority.MANAGER)) ||
                StringUtils.hasText(role.getCrmRoleId());
        boolean nameChanged = false;
        if (!isNew) {
            //We don't allow organizationGUID changes after creation, except for super-users
            if (user.isSuperUser()) {
                role.setOrganizationGUID(role.getOrganizationGUID());
            } else {
                role.setOrganizationGUID(previousRole.getOrganizationGUID());
            }
            previousApplicationIdentifiers.addAll(previousRole.applicationIdentifiers());
            previousApplications.addAll(previousRole.applicationsUsed());
            if (immutableApplicationUsages) {
                role.setApplicationUsages(previousRole.getApplicationUsages());
            } else {
                UserPermissions.assertAddedApplications(user, previousRole, role);
            }
            nameChanged = !previousRole.getName().equals(role.getName());
        }
        if (!immutableApplicationUsages) {
            roleOperations.syncRoleApplicationUsages(role);
        }
        if (isNew) {
            UserPermissions.assertApplicationManager(user, List.of(role));
        }
        Role saved = roleRepository.save(role);
        if (isNew) {
            provisioningService.newGroupRequest(saved);
        } else {
            provisioningService.updateGroupRequest(previousApplicationIdentifiers, saved, nameChanged);
        }
        policyService.syncRolePolicies(saved, previousApplications, saved.applicationsUsed());
        AccessLogger.role(LOG, isNew ? Event.Created : Event.Updated, user, role);

        return ResponseEntity.ok(saved);
    }

    //See RoleRepository#searchByPage
    private List<Role> roleFromQuery(Page<Role> rolesPage, List<Map<String, Object>> applications) {
        List<Role> roles = rolesPage.getContent();

        //Now add all applications, note that we need to preserve ordering of the roles
        Map<Long, List<Map<String, Object>>> applicationGroupedByRoleId =
                applications.stream().collect(Collectors.groupingBy(m -> (Long) m.get("role_id")));
        roles.forEach(role -> {
            //Find all applications with this role id
            List<Map<String, Object>> applicationsForRole = applicationGroupedByRoleId.get(role.getId());
            if (applicationsForRole != null) {
                Set<ApplicationUsage> applicationUsages = applicationsForRole.stream()
                        .map(m -> new ApplicationUsage(
                                new Application(
                                        (String) m.get("manage_id"),
                                        EntityType.valueOf((String) m.get("manage_type"))),
                                null))
                        .collect(Collectors.toSet());
                role.setApplicationUsages(applicationUsages);
            }
        });
        return roles;
    }

}
