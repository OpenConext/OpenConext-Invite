package invite.api;

import invite.audit.UserRoleAuditService;
import invite.config.Config;
import invite.exception.NotAllowedException;
import invite.exception.NotFoundException;
import invite.logging.AccessLogger;
import invite.logging.Event;
import invite.manage.ManageIdentifier;
import invite.model.*;
import invite.provision.ProvisioningService;
import invite.provision.scim.OperationType;
import invite.repository.RemoteProvisionedGroupRepository;
import invite.repository.RemoteProvisionedUserRepository;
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
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static invite.SwaggerOpenIdConfig.API_TOKENS_SCHEME_NAME;
import static invite.SwaggerOpenIdConfig.OPEN_ID_SCHEME_NAME;

@RestController
@RequestMapping(value = {"/api/v1/user_roles", "/api/external/v1/user_roles"}, produces = MediaType.APPLICATION_JSON_VALUE)
@Transactional
@SecurityRequirement(name = OPEN_ID_SCHEME_NAME, scopes = {"openid"})
@EnableConfigurationProperties(Config.class)
@SecurityRequirement(name = API_TOKENS_SCHEME_NAME)
public class UserRoleController implements UserRoleResource {

    private static final Log LOG = LogFactory.getLog(UserRoleController.class);

    @Getter
    private final UserRoleRepository userRoleRepository;
    @Getter
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final ProvisioningService provisioningService;
    private final Config config;
    private final UserRoleOperations userRoleOperations;
    private final UserRoleAuditService userRoleAuditService;
    private final RemoteProvisionedUserRepository remoteProvisionedUserRepository;
    private final RemoteProvisionedGroupRepository remoteProvisionedGroupRepository;

    public UserRoleController(UserRoleRepository userRoleRepository,
                              RoleRepository roleRepository,
                              UserRepository userRepository,
                              ProvisioningService provisioningService,
                              UserRoleAuditService userRoleAuditService,
                              RemoteProvisionedUserRepository remoteProvisionedUserRepository,
                              RemoteProvisionedGroupRepository remoteProvisionedGroupRepository,
                              Config config) {
        this.userRoleRepository = userRoleRepository;
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.provisioningService = provisioningService;
        this.config = config;
        this.userRoleAuditService = userRoleAuditService;
        this.remoteProvisionedUserRepository = remoteProvisionedUserRepository;
        this.remoteProvisionedGroupRepository = remoteProvisionedGroupRepository;
        this.userRoleOperations = new UserRoleOperations(this);
    }

    @GetMapping("roles/{roleId}")
    @Operation(summary = "Get UserRoles by Role", description = "Get all UserRoles for the specified Role")
    @Transactional(readOnly = true)
    public ResponseEntity<List<UserRole>> byRole(@PathVariable("roleId") Long roleId,
                                                 @Parameter(hidden = true) User user) {
        LOG.debug(String.format("GET user_roles/roles/%s for user %s", roleId, user.getEduPersonPrincipalName()));
        User userFromDB = userRepository.getReferenceById(user.getId());
        return this.userRoleOperations.userRolesByRole(roleId,
                role -> UserPermissions.assertRoleAccess(userFromDB, role, Authority.INVITER));
    }

    @GetMapping("managers/{roleId}")
    @Operation(summary = "Get managers by Role", description = "Get all managers for the specified Role")
    @Transactional(readOnly = true)
    public ResponseEntity<List<String>> managersByRole(@PathVariable("roleId") Long roleId,
                                                       @Parameter(hidden = true) User user) {
        LOG.debug(String.format("GET user_roles/managers/%s for user %s", roleId, user.getEduPersonPrincipalName()));
        Role role = this.roleRepository.findById(roleId).orElseThrow(() -> new NotFoundException("Role not found"));

        User userFromDB = userRepository.getReferenceById(user.getId());
        UserPermissions.assertRoleAccess(userFromDB, role, Authority.INVITER);

        List<UserRole> userRoles = userRoleRepository.findByRoleAndAuthorityIn(role, List.of(Authority.MANAGER, Authority.INSTITUTION_ADMIN));
        return ResponseEntity.ok(userRoles.stream()
                .filter(userRole -> !userRole.isExpired())
                .map(userRole -> userRole.getUser().getEmail())
                .toList());
    }

    @GetMapping("/consequences/{roleId}")
    @Operation(summary = "Get consequences of deleting a Role", description = "Get all UserRoles and user information that will be affected by deleting the specified Role")
    @Transactional(readOnly = true)
    public ResponseEntity<List<Map<String, Object>>> consequencesDeleteRole(@PathVariable("roleId") Long roleId,
                                                                            @Parameter(hidden = true) User user) {
        Role role = roleRepository.findById(roleId).orElseThrow(() -> new NotFoundException("Role not found"));
        LOG.debug(String.format("Fetching consequences delete role %s by user %s", role.getName(), user.getEduPersonPrincipalName()));

        User userFromDB = userRepository.getReferenceById(user.getId());
        UserPermissions.assertRoleAccess(userFromDB, role, Authority.INSTITUTION_ADMIN);

        List<UserRole> userRoles = userRoleRepository.findByRole(role);
        List<Map<String, Object>> res = userRoles.stream().map(userRole -> Map.of(
                "authority", userRole.getAuthority().name(),
                "userInfo", userRole.getUser().asMap()
        )).toList();
        return ResponseEntity.ok(res);
    }

    @GetMapping("/search/{roleId}/{guests}")
    @Operation(summary = "Search UserRoles with pagination", description = "Search and paginate UserRoles for the specified Role, filtered by guest status and search query")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<?>> searchPaginated(@PathVariable("roleId") Long roleId,
                                                   @PathVariable("guests") boolean guests,
                                                   @RequestParam(value = "query", required = false, defaultValue = "") String query,
                                                   @RequestParam(value = "pageNumber", required = false, defaultValue = "0") int pageNumber,
                                                   @RequestParam(value = "pageSize", required = false, defaultValue = "10") int pageSize,
                                                   @RequestParam(value = "sort", required = false, defaultValue = "name") String sort,
                                                   @RequestParam(value = "sortDirection", required = false, defaultValue = "ASC") String sortDirection,
                                                   @Parameter(hidden = true) User user) {
        LOG.debug(String.format("GET user_roles/search/%s for user %s", roleId, user.getEduPersonPrincipalName()));

        Role role = roleRepository.findById(roleId).orElseThrow(() -> new NotFoundException("Role not found"));

        User userFromDB = userRepository.getReferenceById(user.getId());
        UserPermissions.assertRoleAccess(userFromDB, role, Authority.INVITER);

        Pageable pageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.fromString(sortDirection), sort));
        Page<Map<String, Object>> page;
        boolean queryHasText = StringUtils.hasText(query);
        query = queryHasText ? URLDecoder.decode(query, Charset.defaultCharset()) : query;
        String parsedQuery = queryHasText ? FullSearchQueryParser.parse(query) : "";
        boolean noSearchTokens = parsedQuery.equals("*");
        if (queryHasText && !noSearchTokens) {
            page = guests ?
                    userRoleRepository.searchGuestsByPageWithKeyword(roleId, parsedQuery, pageable) :
                    userRoleRepository.searchNonGuestsByPageWithKeyword(roleId, parsedQuery, pageable);
        } else if (noSearchTokens) {
            //Rare condition if users search on kb.nl, at@ex where all the parsed tokens are < 3 characters
            query = query.toUpperCase() + "%";
            page = guests ?
                    userRoleRepository.searchGuestsByPageWithStrictSearch(roleId, query, pageable) :
                    userRoleRepository.searchNonGuestsByPageWithStrictSearch(roleId, query, pageable);
        } else {
            page = guests ?
                    userRoleRepository.searchGuestsByPage(roleId, pageable) :
                    userRoleRepository.searchNonGuestsByPage(roleId, pageable);
        }
        return ResponseEntity.ok(page);
    }

    @PostMapping("user_role_provisioning")
    @Operation(summary = "Add Role to a User", description = "Provision the User if the User is unknown and add the Role(s)")
    public ResponseEntity<User> userRoleProvisioning(@Validated @RequestBody UserRoleProvisioning userRoleProvisioning,
                                                     @Parameter(hidden = true) User apiUser) {
        LOG.debug(String.format("POST user_roles/user_role_provisioning for apiuser %s", apiUser.getEduPersonPrincipalName()));
        userRoleProvisioning.validate();
        UserPermissions.assertInstitutionAdmin(apiUser);
        List<Role> roles = userRoleProvisioning.roleIdentifiers.stream()
                .map(roleId -> roleRepository.findById(roleId).orElseThrow(() -> new NotFoundException("Role not found")))
                .toList();
        UserPermissions.assertValidInvitation(apiUser, userRoleProvisioning.intendedAuthority, roles);
        Optional<User> userOptional = Optional.empty();

        if (StringUtils.hasText(userRoleProvisioning.sub)) {
            userOptional = userRepository.findBySubIgnoreCase(userRoleProvisioning.sub);
        } else if (StringUtils.hasText(userRoleProvisioning.eduPersonPrincipalName)) {
            userOptional = userRepository.findByEduPersonPrincipalNameIgnoreCase(userRoleProvisioning.eduPersonPrincipalName);
        } else if (StringUtils.hasText(userRoleProvisioning.email)) {
            userOptional = userRepository.findByEmailIgnoreCase(userRoleProvisioning.email);
        }
        //Provision user if not found - minimal requirement is an email
        User user = userOptional.orElseGet(() -> userRepository.save(new User(userRoleProvisioning)));

        List<UserRole> newUserRoles = roles.stream()
                .map(role -> {
                    Optional<UserRole> existingUserRole = user.userRoleForRole(role);
                    if (existingUserRole.isEmpty()) {
                        return user.addUserRole(new UserRole(
                                apiUser.getName(),
                                user,
                                role,
                                userRoleProvisioning.intendedAuthority,
                                userRoleProvisioning.guestRoleIncluded,
                                role.deriveExpirationDate()));
                    }
                    UserRole userRole = existingUserRole.get();
                    if (!userRole.isExpired()) {
                        return null;
                    }
                    userRole.reactivate(
                            apiUser.getName(),
                            userRoleProvisioning.intendedAuthority,
                            userRoleProvisioning.guestRoleIncluded,
                            role.deriveExpirationDate());
                    return userRole;
                })
                .filter(Objects::nonNull)
                .toList();
        newUserRoles.forEach(userRole -> this.userRoleAuditService.logAction(userRole,
                userRole.getId() == null ? UserRoleAudit.ActionType.ADD : UserRoleAudit.ActionType.UPDATE));
        userRepository.save(user);
        AccessLogger.user(LOG, Event.Created, user);

        provisioningService.newUserRequest(user);
        newUserRoles.forEach(userRole -> provisioningService.updateGroupRequest(userRole, OperationType.add));

        return ResponseEntity.status(201).body(user);
    }

    @PutMapping("")
    @Operation(summary = "Update UserRole expiration date", description = "Update the expiration end date of an existing UserRole")
    public ResponseEntity<Map<String, Integer>> updateUserRoleExpirationDate(@Validated @RequestBody UpdateUserRole updateUserRole,
                                                                             @Parameter(hidden = true) User user) {
        LOG.debug(String.format("PUT user_roles for user %s", user.getEduPersonPrincipalName()));
        UserRole userRole = userRoleRepository.findById(updateUserRole.getUserRoleId()).orElseThrow(() -> new NotFoundException("UserRole not found"));
        if (updateUserRole.getEndDate() != null && !config.isPastDateAllowed() && Instant.now().isAfter(updateUserRole.getEndDate())) {
            throw new NotAllowedException("End date must be after now");
        }
        User userFromDB = userRepository.getReferenceById(user.getId());
        UserPermissions.assertValidInvitation(userFromDB, userRole.getAuthority(), List.of(userRole.getRole()));
        boolean wasDeprovisioned = userRole.isDeprovisioned();
        userRole.renew(updateUserRole.getEndDate());
        userRoleRepository.save(userRole);
        userRoleAuditService.logAction(userRole, UserRoleAudit.ActionType.UPDATE);
        if (wasDeprovisioned && !userRole.isDeprovisioned()) {
            //The expired userRole is made active again
            provisioningService.newUserRequest(userRole.getUser());
            provisioningService.updateGroupRequest(userRole, OperationType.add);
        }
        //If there is a EVA provisioning, then update the account
        provisioningService.updateUserRoleRequest(userRole);
        return Results.createResult();
    }

    @DeleteMapping("/{id}/{isGuest}")
    @Operation(summary = "Delete UserRole", description = "Delete an existing UserRole by ID, or update authority if guest role is included")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Role deleted successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "404", description = "UserRole not found")
    })
    public ResponseEntity<Void> deleteUserRole(@PathVariable("id") Long id,
                                               @PathVariable("isGuest") Boolean isGuest,
                                               @Parameter(hidden = true) User user) {
        LOG.debug(String.format("DELETE user_roles/%s for user %s",id , user.getEduPersonPrincipalName()));

        User userFromDB = userRepository.getReferenceById(user.getId());
        UserRole userRole = userRoleRepository.findById(id).orElseThrow(() -> new NotFoundException("UserRole not found"));
        // Users are allowed to remove themselves from a role
        User userOfUserRole = userRole.getUser();
        if (!userOfUserRole.getId().equals(userFromDB.getId())) {
            UserPermissions.assertValidInvitation(userFromDB, isGuest ? Authority.GUEST : userRole.getAuthority(), List.of(userRole.getRole()));
        }
        if (userRole.isGuestRoleIncluded()) {
            userRole.setGuestRoleIncluded(false);
            if (!isGuest) {
                userRole.setAuthority(Authority.GUEST);
            }
            userRoleRepository.save(userRole);
            userRoleAuditService.logAction(userRole, UserRoleAudit.ActionType.UPDATE);
            AccessLogger.userRole(LOG, Event.Updated, userFromDB, userRole);

        } else {
            userRoleAuditService.logAction(userRole, UserRoleAudit.ActionType.DELETE);
            // Deprovision the user for all provisionings which are exclusively used in this userRole
            provisioningService.deleteUserRoleRequest(userRole);

            userRoleRepository.deleteUserRoleById(id);
            AccessLogger.userRole(LOG, Event.Deleted, userFromDB, userRole);
        }
        return Results.deleteResult();
    }

    @DeleteMapping("/by_provisioned_scim/{remote_user_scim_identifier}/{remote_group_scim_identifier}")
    @Operation(summary = "Delete Role from a User by remote SCIM identifiers",
            description = "Lookup the User and Role by their remote provisioned SCIM identifiers and delete the UserRole")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "UserRole deleted successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "404", description = "User or Role not found")
    })
    public ResponseEntity<Void> deleteUserRoleByProvisionedScim(
            @PathVariable("remote_user_scim_identifier") String remoteUserScimIdentifier,
            @PathVariable("remote_group_scim_identifier") String remoteGroupScimIdentifier,
            @Parameter(hidden = true) User apiUser) {
        LOG.debug(String.format("DELETE user_roles/by_provisioned_scim/%s/%s for apiuser %s",
                remoteUserScimIdentifier, remoteGroupScimIdentifier, apiUser.getEduPersonPrincipalName()));
        UserPermissions.assertInstitutionAdmin(apiUser);

        User user = remoteProvisionedUserRepository.findByRemoteScimIdentifier(remoteUserScimIdentifier)
                .map(RemoteProvisionedUser::getUser)
                .orElseThrow(() -> new NotFoundException("RemoteProvisionedUser not found"));
        Role role = remoteProvisionedGroupRepository.findByRemoteScimIdentifier(remoteGroupScimIdentifier)
                .map(RemoteProvisionedGroup::getRole)
                .orElseThrow(() -> new NotFoundException("RemoteProvisionedGroup not found"));
        UserRole userRole = user.userRoleForRole(role).orElseThrow(() -> new NotFoundException("UserRole not found"));

        userRoleAuditService.logAction(userRole, UserRoleAudit.ActionType.DELETE);
        // Deprovision the user for all provisionings which are exclusively used in this userRole
        provisioningService.deleteUserRoleRequest(userRole);
        userRoleRepository.deleteUserRoleById(userRole.getId());
        AccessLogger.userRole(LOG, Event.Deleted, user, userRole);

        return Results.deleteResult();
    }

}
