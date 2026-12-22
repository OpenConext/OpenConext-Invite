package invite.security;

import invite.WithApplicationTest;
import invite.exception.UserRestrictionException;
import invite.manage.EntityType;
import invite.model.*;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.*;
import java.time.Instant;

import static invite.AbstractTest.ORGANISATION_GUID;
import static java.util.Collections.emptyList;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserPermissionsTest extends WithApplicationTest {

    private final static Random random = new SecureRandom();

    @Test
    void assertSuperUser() {
        User user = new User(true, Map.of());
        UserPermissions.assertSuperUser(user);
        UserPermissions.assertValidInvitation(user, Authority.SUPER_USER, List.of());
        UserPermissions.assertAuthority(user, Authority.MANAGER);
        UserPermissions.assertRoleAccess(user, null, null);
    }

    @Test
    void assertValidInvitationSuperUser() {
        assertThrows(UserRestrictionException.class, () ->
                UserPermissions.assertValidInvitation(new User(new HashMap<>()), Authority.SUPER_USER, new ArrayList<>()));
        String organizationGUID = UUID.randomUUID().toString();
        User user = new User();
        user.setInstitutionAdmin(true);
        user.setOrganizationGUID(organizationGUID);

        Role role = new Role();
        role.setOrganizationGUID(organizationGUID);
        UserPermissions.assertValidInvitation(user, Authority.MANAGER, List.of(role));
    }

    @Test
    void assertValidInvitationInstitutionAdmin() {
        User user = new User();
        user.setInstitutionAdmin(true);
        user.setApplications(List.of(Map.of("id", "1")));

        Role role = new Role();
        role.applicationsUsed().add(new Application("1", EntityType.SAML20_SP));

        UserPermissions.assertValidInvitation(user, Authority.INSTITUTION_ADMIN, new ArrayList<>());
    }

    @Test
    void assertInvalidInvitationWithoutRolesForNonInstitutionAdmin() {
        User user = new User();
        user.setApplications(List.of(Map.of("id", "1")));
        assertThrows(UserRestrictionException.class, () ->
                UserPermissions.assertValidInvitation(user, Authority.INVITER, new ArrayList<>()));
        assertThrows(UserRestrictionException.class, () ->
                UserPermissions.assertValidInvitation(user, Authority.APPLICATION_MANAGER, new ArrayList<>()));
    }

    @Test
    void assertInvalidInvitationInstitutionAdmin() {
        User user = new User();
        user.setApplications(List.of(Map.of("id", "1")));
        Role role = new Role();
        role.applicationsUsed().add(new Application("1", EntityType.SAML20_SP));
        user.setUserRoles(Set.of(new UserRole(Authority.MANAGER, role)));

        assertThrows(UserRestrictionException.class, () ->
                UserPermissions.assertValidInvitation(new User(new HashMap<>()), Authority.INSTITUTION_ADMIN, List.of(role)));
    }

    @Test
    void assertNotSuperUser() {
        User user = new User(false, Map.of());
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertSuperUser(user));
    }

    @Test
    void assertAuthority() {
        User user = userWithRole(Authority.MANAGER, "identifier");
        UserPermissions.assertAuthority(user, Authority.MANAGER);
    }

    @Test
    void assertInvalidAuthority() {
        User user = userWithRole(Authority.INVITER, "identifier");
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertAuthority(user, Authority.MANAGER));
    }

    @Test
    void assertValidManagerInvitation() {
        User user = userWithRole(Authority.MANAGER, "mail");
        userWithRole(user, Authority.MANAGER, "cloud");
        UserPermissions.assertValidInvitation(user, Authority.INVITER, user.getUserRoles().stream().map(UserRole::getRole).toList());
    }

    @Test
    void assertValidInvitation() {
        User user = userWithRole(Authority.INVITER, "mail");
        UserPermissions.assertValidInvitation(user, Authority.GUEST, user.getUserRoles().stream().map(UserRole::getRole).toList());
    }

    @Test
    void assertInvalidManagerInvitation() {
        User user = userWithRole(Authority.INVITER, "mail");
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertValidInvitation(user, Authority.INVITER, user.getUserRoles().stream().map(UserRole::getRole).toList()));
    }

    @Test
    void assertInvalidInvitation() {
        User user = userWithRole(Authority.INVITER, "mail");
        Role role = new Role("name", "description", application("manageIdentifier", EntityType.SAML20_SP), 365, false, false);
        role.setId(random.nextLong());
        List<Role> roles = List.of(role);
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertValidInvitation(user, Authority.GUEST, roles));
    }

    @Test
    void assertRoleAccess() {
        String identifier = UUID.randomUUID().toString();
        User user = userWithRole(Authority.GUEST, identifier);
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertRoleAccess(user, user.getUserRoles().iterator().next().getRole(), Authority.INVITER));
    }

    @Test
    void assertRoleAccessManager() {
        String identifier = UUID.randomUUID().toString();
        User user = userWithRole(Authority.MANAGER, identifier);
        Role role = new Role("name", "description", application(identifier, EntityType.SAML20_SP), 365, false, false);
        role.setId(random.nextLong());
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertRoleAccess(user, role, Authority.MANAGER));
    }

    @Test
    void expiredUserRolesDoNotGiveAnyRights() {
        User user = userWithRole(Authority.MANAGER, UUID.randomUUID().toString());
        UserRole userRole = user.getUserRoles().iterator().next();
        Role role = userRole.getRole();
        UserPermissions.assertAuthority(user, Authority.MANAGER);
        UserPermissions.assertRoleAccess(user, role, Authority.MANAGER);
        UserPermissions.assertValidInvitation(user, Authority.GUEST, List.of(role));

        userRole.setEndDate(Instant.now().minusSeconds(60));

        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertAuthority(user, Authority.MANAGER));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertRoleAccess(user, role, Authority.MANAGER));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertValidInvitation(user, Authority.GUEST, List.of(role)));
    }

    @Test
    void assertRoleAccessInstitutionAdmin() {
        String identifier = UUID.randomUUID().toString();
        User user = userWithRole(Authority.INSTITUTION_ADMIN, identifier);
        user.setOrganizationGUID(identifier);
        Role role = new Role("name", "description", application(identifier, EntityType.SAML20_SP), 365, false, false);
        role.setId(random.nextLong());
        role.setOrganizationGUID(identifier);
        UserPermissions.assertRoleAccess(user, role, Authority.MANAGER);
    }

    @Test
    void assertNoRoleAccess() {
        String identifier = UUID.randomUUID().toString();
        User user = userWithRole(Authority.GUEST, identifier);
        Role role = new Role("name", "description", application(identifier, EntityType.SAML20_SP), 365, false, false);
        role.setId(random.nextLong());
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertRoleAccess(user, role, Authority.INVITER));
    }

    @Test
    void institutionAdminWithRegularRole() {
        String organizationGUID = UUID.randomUUID().toString();
        User user = new User();
        user.setOrganizationGUID(organizationGUID);
        user.setInstitutionAdmin(true);
        //May invite users for this role because of organization GUID
        Role role = new Role("institution-admin-role", "description", application(organizationGUID, EntityType.SAML20_SP), 365, false, false);
        role.setId(random.nextLong());
        role.setOrganizationGUID(organizationGUID);
        //May invite users for this role because of role membership
        Role manager = new Role("manager-role", "description", application(UUID.randomUUID().toString(), EntityType.SAML20_SP), 365, false, false);
        manager.setId(random.nextLong());
        user.addUserRole(new UserRole(Authority.MANAGER, manager));
        UserPermissions.assertValidInvitation(user, Authority.INVITER, List.of(role, manager));
    }

    @Test
    void assertApplicationManager() {
        Set<ApplicationUsage> applicationUsages = application(UUID.randomUUID().toString(), EntityType.SAML20_SP);
        Role appManagerRole = new Role("role", "description", applicationUsages, 365, false, false);

        User user = new User();
        user.setOrganizationGUID(UUID.randomUUID().toString());
        user.setInstitutionAdmin(true);
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(user, List.of(appManagerRole)));

        appManagerRole.setOrganizationGUID(user.getOrganizationGUID());
        UserPermissions.assertApplicationManager(user, List.of(appManagerRole));

        user.setSuperUser(true);
        UserPermissions.assertApplicationManager(user, emptyList());

        User appManager = new User();
        Application application = applicationUsages.iterator().next().getApplication();
        application.setId(1L);
        appManager.getUserApplications().add(new UserApplication(user, application));
        UserPermissions.assertApplicationManager(appManager, List.of(appManagerRole));

        Set<ApplicationUsage> notOwnerApplicationUsages = application(UUID.randomUUID().toString(), EntityType.OIDC10_RP);
        Role notOwnedRole = new Role("role", "description", notOwnerApplicationUsages, 365, false, false);
        Application notOwnedApplication = notOwnerApplicationUsages.iterator().next().getApplication();
        notOwnedApplication.setId(99L);
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(appManager, List.of(appManagerRole, notOwnedRole)));

        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(new User()));

        User institutionAdmin = new User();
        institutionAdmin.setInstitutionAdmin(true);
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(institutionAdmin, List.of(appManagerRole)));
    }

    @Test
    void assertValidApplicationManagerInvitation() {

        Map<String, Object> application = Map.of(
                "institutionGuid", ORGANISATION_GUID,
                "entityid", "https://mock.idp");

        List<Map<String, Object>> applications = List.of(application);

        //Not an application manager invitation, so no checks are done at all, even with a null user
        UserPermissions.assertValidApplicationManagerInvitation(null, Authority.MANAGER, applications);

        //Null user with an application manager invitation
        assertThrows(UserRestrictionException.class, () ->
                UserPermissions.assertValidApplicationManagerInvitation(null, Authority.APPLICATION_MANAGER, applications));

        //Super user is always allowed
        User superUser = new User(true, Map.of());
        UserPermissions.assertValidApplicationManagerInvitation(superUser, Authority.APPLICATION_MANAGER, applications);

        //Institution admin is allowed
        User institutionAdmin = new User();
        institutionAdmin.setInstitutionAdmin(true);
        institutionAdmin.setOrganizationGUID(ORGANISATION_GUID);
        UserPermissions.assertValidApplicationManagerInvitation(institutionAdmin, Authority.APPLICATION_MANAGER, applications);

        //Regular user is not allowed
        User user = new User();
        assertThrows(UserRestrictionException.class, () ->
                UserPermissions.assertValidApplicationManagerInvitation(user, Authority.APPLICATION_MANAGER, applications));

        //Institution admin is allowed, but organization needs to be equal as the coin:institution_guid of all the applications
        institutionAdmin.setOrganizationGUID("nope");
        assertThrows(UserRestrictionException.class, () ->
                UserPermissions.assertValidApplicationManagerInvitation(institutionAdmin, Authority.APPLICATION_MANAGER,
                        applications));
    }

    @Test
    void assertRoleAccessApplicationManager() {
        Set<ApplicationUsage> applicationUsages = application(UUID.randomUUID().toString(), EntityType.SAML20_SP);
        Role role = new Role("role", "description", applicationUsages, 365, false, false);

        User user = new User();
        Application application = applicationUsages.iterator().next().getApplication();
        user.addUserApplication(new UserApplication(application));
        UserPermissions.assertRoleAccess(user, role, Authority.MANAGER);
    }

    @Test
    void nullPointerHygiene() {
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertSuperUser(null));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertInstitutionAdmin(null));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertInstitutionAdmin(new User()));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertAuthority(null, Authority.GUEST));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertValidInvitation(null, Authority.GUEST, emptyList()));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertRoleAccess(null, null, Authority.GUEST));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertRoleAccess(new User(), null, Authority.GUEST));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(null, null));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(new User(), null));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(new User(), emptyList()));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertApplicationManager(null));
    }

    private User userWithRole(Authority authority, String manageIdentifier) {
        return userWithRole(new User(), authority, manageIdentifier);
    }

    private User userWithRole(User user, Authority authority, String manageIdentifier) {
        Role role = new Role("name", "description", application(manageIdentifier, EntityType.SAML20_SP), 365, false, false);
        role.setId(random.nextLong());
        user.addUserRole(new UserRole(authority, role));
        return user;
    }

    @Test
    void institutionAdminWithoutOrganizationGUIDOwnsNoRoles() {
        User user = new User();
        user.setInstitutionAdmin(true);
        Role role = new Role();
        role.setId(1L);
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertRoleAccess(user, role, Authority.GUEST));
        assertThrows(UserRestrictionException.class, () -> UserPermissions.assertValidInvitation(user, Authority.GUEST, List.of(role)));
    }

}
