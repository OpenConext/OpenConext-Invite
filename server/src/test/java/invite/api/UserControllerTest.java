package invite.api;

import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import invite.AbstractTest;
import invite.AccessCookieFilter;
import invite.DefaultPage;
import invite.exception.NotFoundException;
import invite.manage.EntityType;
import invite.model.Application;
import invite.model.Authority;
import invite.model.RemoteProvisionedUser;
import invite.model.Role;
import invite.model.User;
import invite.model.UserApplication;
import invite.model.UserRole;
import io.restassured.common.mapper.TypeRef;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("unchecked")
class UserControllerTest extends AbstractTest {

    @Test
    void config() {
        Map res = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(Map.class);
        assertFalse((Boolean) res.get("authenticated"));
    }

    @Test
    void configNewUserWithOauth2Login() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "nope");

        Map res = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(Map.class);
        assertFalse((Boolean) res.get("authenticated"));
        assertEquals("John Doe", res.get("name"));
    }

    @Test
    void configMissingAttributes() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "");

        Map res = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(Map.class);
        assertFalse((Boolean) res.get("authenticated"));
        assertEquals(1, ((List) res.get("missingAttributes")).size());
    }

    @Test
    void configMissingAttributesGuest() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "", map -> {
            map.put("schac_home_organization", "");
            map.put("name", "");
            map.put("nickname", "");
            map.put("display_name", "");
            map.put("preferred_username", "");
            map.put("family_name", "");
            map.put("given_name", "");
            return map;
        });

        Map res = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("guest", "true")
                .get("/api/v1/users/config")
                .as(Map.class);
        assertFalse((Boolean) res.get("authenticated"));
        assertEquals(4, ((List) res.get("missingAttributes")).size());
    }

    @Test
    void meWithOauth2Login() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", "urn:collab:person:example.com:admin");

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(User.class);
        assertEquals("urn:collab:person:example.com:admin", user.getEmail());

        Map res = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(Map.class);
        assertTrue((Boolean) res.get("authenticated"));
    }

    @Test
    void menu() throws Exception {
        String sub = "urn:collab:person:example.com:admin";
        stubFor(get(urlPathMatching("/access/api/external/v1/menu"))
                .withQueryParam("sub", equalTo(sub))
                .withQueryParam("organizationId", equalTo("7"))
                .withBasicAuth("invite", "secret")
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(Map.of(
                                "menuItems", List.of("home", "invite"),
                                "organizations", List.of(Map.of("id", 1, "name", "Org")))))));
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/menu?organizationId=7", sub);

        Map<String, Object> menu = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(new TypeRef<>() {
                });
        assertEquals(List.of("home", "invite"), menu.get("menuItems"));
        assertEquals(1, ((List<?>) menu.get("organizations")).size());
    }

    @Test
    void menuPassesOrganizationGuid() throws Exception {
        //The institution admin has an organizationGUID, Access needs it for users it does not know yet
        stubFor(get(urlPathMatching("/access/api/external/v1/menu"))
                .withQueryParam("sub", equalTo(INSTITUTION_ADMIN_SUB))
                .withQueryParam("organization_guid", equalTo(ORGANISATION_GUID))
                .withBasicAuth("invite", "secret")
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(Map.of(
                                "menuItems", List.of("home", "invite"),
                                "organizations", List.of(),
                                "unknownExternalUser", false)))));
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/menu", INSTITUTION_ADMIN_SUB);

        Map<String, Object> menu = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(new TypeRef<>() {
                });
        assertEquals(List.of("home", "invite"), menu.get("menuItems"));
        assertFalse((Boolean) menu.get("unknownExternalUser"));
    }

    @Test
    void accessOrganizations() throws Exception {
        //The manager manages the Wiki role, which belongs to ORGANISATION_GUID
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/access-organizations", MANAGE_SUB);
        stubFor(post(urlPathMatching("/manage/api/internal/search/saml20_idp")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(localManage.identityProvidersByInstitutionalGUID(ORGANISATION_GUID)))));

        List<Map<String, Object>> organizations = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(new TypeRef<>() {
                });
        assertFalse(organizations.isEmpty());
        organizations.forEach(organization -> {
            assertEquals(ORGANISATION_GUID, organization.get("organizationGUID"));
            assertEquals(1, organization.get("roleCount"));
            assertNotNull(organization.get("manageIdentifier"));
            assertNotNull(organization.get("name:en"));
        });
    }

    @Test
    void accessOrganizationsGuest() throws Exception {
        //Guest roles are not managed by the user
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/access-organizations", GUEST_SUB);

        List<Map<String, Object>> organizations = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(new TypeRef<>() {
                });
        assertTrue(organizations.isEmpty());
    }

    @Test
    void configExposesAccessMenuEnabled() {
        Map<String, Object> res = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(new TypeRef<>() {
                });
        assertTrue((Boolean) res.get("accessMenuEnabled"));
    }

    @Test
    void menuAccessUnavailable() throws Exception {
        stubFor(get(urlPathMatching("/access/api/external/v1/menu"))
                .willReturn(aResponse().withStatus(500)));
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/menu", "urn:collab:person:example.com:admin");

        Map<String, Object> menu = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(new TypeRef<>() {
                });
        //Invite stays usable without Access
        assertEquals(List.of("invite"), menu.get("menuItems"));
        assertTrue((Boolean) menu.get("fallback"));
    }

    @Test
    void menuUnknownUserInAccess() throws Exception {
        stubFor(get(urlPathMatching("/access/api/external/v1/menu"))
                .willReturn(aResponse().withStatus(404)));
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/menu", "urn:collab:person:example.com:admin");

        Map<String, Object> menu = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(new TypeRef<>() {
                });
        assertEquals(List.of("invite"), menu.get("menuItems"));
    }

    @Test
    void meWithUserApplicationMap() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", APPLICATION_MANAGER_SUB);
        //For UserApplication enrichments
        stubForManagerProvidersByIdIn(EntityType.OIDC10_RP, List.of("6"));

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(User.class);
        Map<String, Object> applicationMap = user.getUserApplications().iterator().next().getApplicationMap();
        assertEquals("Cloud EN", applicationMap.get("name:en"));
        assertEquals("urn:collab:person:example.com:application_manager", user.getEmail());

        Map res = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(Map.class);
        assertTrue((Boolean) res.get("authenticated"));
    }

    @Test
    void institutionAdminProvision() throws Exception {
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", "new_institution_admin",
                institutionalAdminEntitlementOperator(ORGANISATION_GUID));

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(User.class);
        assertNotNull(user.getId());
        assertTrue(user.isInstitutionAdmin());
        assertEquals(ORGANISATION_GUID, user.getOrganizationGUID());
        List<Map<String, Object>> applications = user.getApplications();
        assertEquals(5, applications.size());
        Map<String, Object> wiki = applications.stream().filter(m -> m.get("entityid").equals("https://wiki"))
                .findFirst().get();
        assertTrue((Boolean) wiki.get("receivesMemberships"));

        Map res = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(Map.class);
        assertTrue((Boolean) res.get("authenticated"));
    }

    @Test
    void meWithRoles() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", INVITER_SUB);

        String body = objectMapper.writeValueAsString(List.of(localManage.providerById(EntityType.OIDC10_RP, "5")));
        stubFor(post(urlPathMatching("/manage/api/internal/rawSearch/oidc10_rp")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(body)));

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .as(User.class);
        List<String> roleNames = Stream.of("Mail", "Calendar").sorted().toList();

        assertEquals(roleNames, user.getUserRoles().stream().map(userRole -> userRole.getRole().getName()).sorted().toList());
        List<Object> applicationIdentifiers = user.getUserRoles().stream()
                .map(userRole -> userRole.getRole().getApplicationMaps().get(0).get("id")).sorted().toList();
        assertEquals(List.of("5", "5"), applicationIdentifiers);
    }

    @Test
    void loginWithOauth2Login() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow(
                "/api/v1/users/login?force=true&hash=" + Authority.GUEST.name(),
                "urn:collab:person:example.com:admin",
                authorizationUrl -> {
                    MultiValueMap<String, String> queryParams = UriComponentsBuilder.fromUriString(authorizationUrl).build().getQueryParams();
                    String prompt = queryParams.getFirst("prompt");
                    assertEquals("login", prompt);
                    String loginHint = URLDecoder.decode(queryParams.getFirst("login_hint"), StandardCharsets.UTF_8);
                    assertEquals("https://login.test2.eduid.nl", loginHint);
                },
                m -> m);

        String location = given()
                .redirects()
                .follow(false)
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get(accessCookieFilter.apiURL())
                .header("Location");
        assertEquals("http://localhost:3000/roles", location);
    }

    @Test
    void meWithImpersonation() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        User manager = userRepository.findBySubIgnoreCase(MANAGE_SUB).get();
        stubForManageProviderById(EntityType.SAML20_SP, "1");
        super.stubForManageProviderByEntityID(EntityType.SAML20_SP, "https://wiki");
        super.stubForManageProviderByEntityID(EntityType.OIDC10_RP, "https://calendar");


        User user = given()
                .when()
                .header("X-IMPERSONATE-ID", manager.getId().toString())
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/me")
                .as(User.class);
        assertEquals(MANAGE_SUB, user.getSub());
    }

    @Test
    void delete() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        User institutionAdmin = userRepository.findBySubIgnoreCase(INSTITUTION_ADMIN_SUB).get();

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", institutionAdmin.getId())
                .delete("/api/v1/users/{userId}")
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());
        Optional<User> userOptional = userRepository.findBySubIgnoreCase(INSTITUTION_ADMIN_SUB);
        assertTrue(userOptional.isEmpty());
    }

    @Test
    void meWithImpersonationInstitutionAdmin() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        User institutionAdmin = userRepository.findBySubIgnoreCase(INSTITUTION_ADMIN_SUB).get();
        stubForManageProvidersAllowedByIdP(institutionAdmin.getOrganizationGUID());

        User user = given()
                .when()
                .header("X-IMPERSONATE-ID", institutionAdmin.getId().toString())
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/me")
                .as(User.class);
        assertEquals(INSTITUTION_ADMIN_SUB, user.getEduPersonPrincipalName());
        assertEquals(5, user.getApplications().size());
        assertEquals(EntityType.SAML20_IDP.collectionName(), user.getInstitution().get("type"));
    }

    @Test
    void meWithNotAllowedImpersonation() throws Exception {
        super.stubForManageProvisioning(List.of("1", "5"));

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", MANAGE_SUB);

        User guest = userRepository.findBySubIgnoreCase(GUEST_SUB).get();
        super.stubForManageProviderByEntityID(EntityType.SAML20_SP, "https://wiki");
        super.stubForManageProviderByEntityID(EntityType.OIDC10_RP, "https://calendar");

        User user = given()
                .when()
                .header("X-IMPERSONATE-ID", guest.getId().toString())
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/me")
                .as(User.class);
        assertEquals(MANAGE_SUB, user.getSub());
    }

    @Test
    void meWithAccessToken() throws IOException {
        User user = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .auth()
                .oauth2(opaqueAccessToken(
                        "urn:collab:person:example.com:admin",
                        "introspect.json",
                        "jdoe@example.com"))
                .get("/api/external/v1/users/me")
                .as(User.class);
        assertEquals("jdoe@example.com", user.getEmail());
    }

    @Test
    void search() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<User> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "mary")
                .get("/api/v1/users/search")
                .as(new TypeRef<>() {
                });
        assertEquals(1, page.getTotalElements());
    }

    @Test
    void searchStrictMode() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<User> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "ma")
                .get("/api/v1/users/search")
                .as(new TypeRef<>() {
                });
        assertEquals(1, page.getTotalElements());
    }

    @Test
    void searchWithAtSign() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<User> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "james.doe@example.com")
                .get("/api/v1/users/search")
                .as(new TypeRef<>() {
                });
        assertEquals(1, page.getTotalElements());
    }

    @Test
    void searchPaginated() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "exam")
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 3)
                .queryParam("sort", "given_name")
                .queryParam("sortDirection", Sort.Direction.ASC.name())
                .get("/api/v1/users/search")
                .as(new TypeRef<>() {
                });
        assertEquals(3, page.getContent().size());
        assertEquals(7, page.getTotalElements());
    }

    @Test
    void searchPaginatedSortedAuthority() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "exam")
                .queryParam("pageNumber", 1)
                .queryParam("pageSize", 2)
                .queryParam("sort", "authority")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .get("/api/v1/users/search")
                .as(new TypeRef<>() {
                });
        assertEquals(2, page.getContent().size());
        assertEquals(7, page.getTotalElements());
    }

    @Test
    void searchByApplication() throws Exception {
        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        DefaultPage<Map<String, Object>> usersPage = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "doe")
                .get("/api/v1/users/search-by-application")
                .as(new TypeRef<>() {
                });
        assertEquals(3, usersPage.getTotalElements());
        assertEquals(3, usersPage.getContent().size());
        //Sorted by name default
        List<String> names = usersPage.getContent().stream().map(m -> (String) m.get("name")).toList();
        assertEquals(List.of("Ann Doe", "James Doe", "Mary Doe"), names);
    }

    @Test
    void institutionAdmins() throws Exception {
        userRepository.findAll().forEach(user ->{
            user.setOrganizationGUID(ORGANISATION_GUID);
            user.setInstitutionAdmin(true);
            userRepository.save(user);
        });
        userRepository.flush();

        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        List<Map<String, String>> admins = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/institutionAdmins")
                .as(new TypeRef<>() {
                });
        assertEquals(7, admins.size());
    }

    @Test
    void institutionAdminsIncludeMe() throws Exception {
        userRepository.findAll().forEach(user ->{
            user.setOrganizationGUID(ORGANISATION_GUID);
            user.setInstitutionAdmin(true);
            userRepository.save(user);
        });
        userRepository.flush();

        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        List<Map<String, String>> admins = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("includeMe", true)
                .get("/api/v1/users/institutionAdmins")
                .as(new TypeRef<>() {
                });
        assertEquals(8, admins.size());
    }

    @Test
    void institutionAdminsForbidden() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", GUEST_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/institutionAdmins")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    //Manage id 5 (https://calendar) is owned by the institution of the institution admin, manage id 6 is not
    private User applicationManagerOf(List<String> manageIdentifiers) {
        User existing = userRepository.findBySubIgnoreCase(APPLICATION_MANAGER_SUB).get();
        existing.getUserApplications().clear();
        //Save in between, as the inserts are executed before the deletes
        userRepository.save(existing);
        User applicationManager = userRepository.findBySubIgnoreCase(APPLICATION_MANAGER_SUB).get();
        manageIdentifiers.forEach(manageId -> applicationManager.addUserApplication(new UserApplication(
                applicationRepository.findByManageIdAndManageTypeOrderById(manageId, EntityType.OIDC10_RP)
                        .orElseGet(() -> applicationRepository.save(new Application(manageId, EntityType.OIDC10_RP))))));
        userRepository.save(applicationManager);
        assertEquals(Set.copyOf(manageIdentifiers), managedApplications());
        return applicationManager;
    }

    private Set<String> managedApplications() {
        return userRepository.findBySubIgnoreCase(APPLICATION_MANAGER_SUB).get().getUserApplications().stream()
                .map(userApplication -> userApplication.getApplication().getManageId())
                .collect(Collectors.toSet());
    }

    private ValidatableResponse removeApplicationManager(String sub, User applicationManager) throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", sub);
        return given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", applicationManager.getId())
                .put("/api/v1/users/removeApplicationManager/{userId}")
                .then();
    }

    @Test
    void removeApplicationManagerOtherInstitution() throws Exception {
        User applicationManager = applicationManagerOf(List.of("6"));
        stubForManagerProvidersByIdIn(EntityType.OIDC10_RP, List.of("6"));

        removeApplicationManager(INSTITUTION_ADMIN_SUB, applicationManager)
                .statusCode(HttpStatus.FORBIDDEN.value());
        assertEquals(Set.of("6"), managedApplications());
    }

    @Test
    void removeApplicationManagerUnknownInManage() throws Exception {
        User applicationManager = applicationManagerOf(List.of("5"));
        stubForManagerProvidersByIdIn(EntityType.OIDC10_RP, List.of());

        removeApplicationManager(INSTITUTION_ADMIN_SUB, applicationManager)
                .statusCode(HttpStatus.FORBIDDEN.value());
        assertEquals(Set.of("5"), managedApplications());
    }

    @Test
    void removeApplicationManagerOnlyOwnInstitution() throws Exception {
        User applicationManager = applicationManagerOf(List.of("5", "6"));
        stubForManagerProvidersByIdIn(EntityType.OIDC10_RP, List.of("5", "6"));

        removeApplicationManager(INSTITUTION_ADMIN_SUB, applicationManager)
                .statusCode(HttpStatus.OK.value());
        assertEquals(Set.of("6"), managedApplications());
    }

    @Test
    void removeApplicationManagerSuperUser() throws Exception {
        User applicationManager = applicationManagerOf(List.of("5", "6"));

        removeApplicationManager(SUPER_SUB, applicationManager)
                .statusCode(HttpStatus.OK.value());
        assertEquals(Set.of(), managedApplications());
    }

    @Test
    void removeApplicationManager() throws Exception {
        User applicationManager = applicationManagerOf(List.of("5"));
        stubForManagerProvidersByIdIn(EntityType.OIDC10_RP, List.of("5"));

        removeApplicationManager(INSTITUTION_ADMIN_SUB, applicationManager)
                .statusCode(HttpStatus.OK.value());
        assertEquals(Set.of(), managedApplications());
    }

    @Test
    void removeApplicationManagerForbidden() throws Exception {
        User applicationManager = userRepository.findBySubIgnoreCase(APPLICATION_MANAGER_SUB).get();

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", GUEST_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", applicationManager.getId())
                .put("/api/v1/users/removeApplicationManager/{userId}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void removeApplicationManagerNotFound() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", 999999L)
                .put("/api/v1/users/removeApplicationManager/{userId}")
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value());
    }

    @Test
    void removeInstitutionAdmin() throws Exception {
        User other = userRepository.findBySubIgnoreCase(INVITER_SUB).get();
        other.setInstitutionAdmin(true);
        other.setInstitutionAdminByInvite(true);
        other.setOrganizationGUID(ORGANISATION_GUID);
        userRepository.save(other);
        userRepository.flush();

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", other.getId())
                .put("/api/v1/users/removeInstitutionAdmin/{userId}")
                .then()
                .statusCode(200);

        User updated = userRepository.findById(other.getId()).get();
        assertFalse(updated.isInstitutionAdmin());
        assertFalse(updated.isInstitutionAdminByInvite());
        assertNull(updated.getOrganizationGUID());
    }

    @Test
    void removeInstitutionAdminNotInvited() throws Exception {
        User other = userRepository.findBySubIgnoreCase(GUEST_SUB).get();

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", other.getId())
                .put("/api/v1/users/removeInstitutionAdmin/{userId}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void removeInstitutionAdminDifferentInstitution() throws Exception {
        User other = userRepository.findBySubIgnoreCase(INVITER_SUB).get();
        other.setInstitutionAdmin(true);
        other.setInstitutionAdminByInvite(true);
        other.setOrganizationGUID(UUID.randomUUID().toString());
        userRepository.save(other);
        userRepository.flush();

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", other.getId())
                .put("/api/v1/users/removeInstitutionAdmin/{userId}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void removeInstitutionAdminForbiddenCaller() throws Exception {
        User other = userRepository.findBySubIgnoreCase(INSTITUTION_ADMIN_SUB).get();

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", GUEST_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("userId", other.getId())
                .put("/api/v1/users/removeInstitutionAdmin/{userId}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void searchByApplicationStrictMode() throws Exception {
        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        DefaultPage<Map<String, Object>> usersPage = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "ja")
                .get("/api/v1/users/search-by-application")
                .as(new TypeRef<>() {
                });
        assertEquals(1, usersPage.getTotalElements());
    }

    @Test
    void searchByApplicationSchacHomeStrictMode() throws Exception {
        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        DefaultPage<Map<String, Object>> usersPage = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "ex")
                .get("/api/v1/users/search-by-application")
                .as(new TypeRef<>() {
                });
        assertEquals(3, usersPage.getTotalElements());
    }

    @Test
    void searchAllUsersByApplication() throws Exception {
        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        DefaultPage<Map<String, Object>> usersPage = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("pageSize", 1)
                .get("/api/v1/users/search-by-application")
                .as(new TypeRef<>() {
                });
        assertEquals(4, usersPage.getTotalElements());
        assertEquals(1, usersPage.getContent().size());
    }

    @Test
    void searchUsersByApplicationSortEndDate() throws Exception {
        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        DefaultPage<Map<String, Object>> usersPage = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("query", "exam")
                .queryParam("pageNumber", 1)
                .queryParam("pageSize", 2)
                .queryParam("sort", "endDate")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .get("/api/v1/users/search-by-application")
                .as(new TypeRef<>() {
                });
        assertEquals(4, usersPage.getTotalElements());
        assertEquals(2, usersPage.getContent().size());
    }

    @Test
    void otherByInstitutionAdmin() throws Exception {
        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        Long id = userRepository.findBySubIgnoreCase(GUEST_SUB).get().getId();

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("id", id)
                .get("/api/v1/users/other/{id}")
                .as(User.class);
        Set<UserRole> userRoles = user.getUserRoles();
        assertEquals(3, userRoles.size());
    }

    @Test
    void otherBYInstitutionAdminForbidden() throws Exception {
        //Institution admin is enriched with Manage information
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        Long id = userRepository.findBySubIgnoreCase(SUPER_SUB).get().getId();
        super.stubForManageProviderByEntityID(EntityType.OIDC10_RP, "https://calendar");

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("id", id)
                .get("/api/v1/users/other/{id}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void other() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);
        Long id = userRepository.findBySubIgnoreCase(INVITER_SUB).get().getId();

        super.stubForManageProviderByEntityID(EntityType.OIDC10_RP, "https://calendar");

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("id", id)
                .get("/api/v1/users/other/{id}")
                .as(User.class);
        Set<UserRole> userRoles = user.getUserRoles();
        assertEquals(2, userRoles.size());
        assertEquals(List.of("5", "5"), userRoles.stream().map(userRole -> userRole.getRole().getApplicationMaps().get(0).get("id")).toList());
    }

    @Test
    void otherWithUserApplicationMap() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);
        Long id = userRepository.findBySubIgnoreCase(APPLICATION_MANAGER_SUB).get().getId();
        //For UserApplication enrichments
        stubForManagerProvidersByIdIn(EntityType.OIDC10_RP, List.of("6"));

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("id", id)
                .get("/api/v1/users/other/{id}")
                .as(User.class);
        Map<String, Object> applicationMap = user.getUserApplications().iterator().next().getApplicationMap();
        assertNotNull(applicationMap);
        assertEquals("Cloud EN", applicationMap.get("name:en"));
    }

    @Test
    void otherWithUnknownUserApplication() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);
        Long id = userRepository.findBySubIgnoreCase(APPLICATION_MANAGER_SUB).get().getId();
        //The application no longer exists in Manage
        stubForManagerProvidersByIdIn(EntityType.OIDC10_RP, List.of());

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("id", id)
                .get("/api/v1/users/other/{id}")
                .as(User.class);
        Map<String, Object> applicationMap = user.getUserApplications().iterator().next().getApplicationMap();
        assertEquals(true, applicationMap.get("unknown"));
    }

    @Test
    void meForUserWithOrganisation() throws Exception {
        //Regression: the lazy organisation must not be serialized, as there is no session left at that point
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", KB_USER_SUB);

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/me")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .as(User.class);
        assertEquals(KB_USER_SUB, user.getSub());
        assertNull(user.getCrmOrganisation());
    }

    @Test
    void otherWithOrganisation() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);
        Long id = userRepository.findBySubIgnoreCase(KB_USER_SUB).get().getId();

        User user = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("id", id)
                .get("/api/v1/users/other/{id}")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .as(User.class);
        assertNotNull(user.getCrmOrganisation());
        assertNotNull(user.getCrmOrganisation().getCrmOrganisationId());
    }

    @Test
    void institutionAdminsbyRole() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_WIKI_SUB);
        Role role = roleRepository.findByName("Wiki").get();

        List<User> users = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("roleId", role.getId())
                .get("/api/v1/users/institution-admins/{roleId}")
                .as(new TypeRef<>() {
                });
        assertEquals(1, users.size());
        User user = users.getFirst();
        assertTrue(user.isInstitutionAdmin());
        assertEquals(user.getOrganizationGUID(), role.getOrganizationGUID());
    }

    @Test
    void institutionAdminsbyRoleWhenCallerIsIncludedInResult() throws Exception {
        //The institution admin is a member of the same organization as the role and therefore
        //shows up in its own result-list. This used to trigger a Hibernate proxy / Jackson
        //serialization error because the caller was first loaded with getReferenceById.
        Role role = roleRepository.findByName("Wiki").get();

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        List<User> users = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParams("roleId", role.getId())
                .get("/api/v1/users/institution-admins/{roleId}")
                .as(new TypeRef<>() {
                });
        assertEquals(1, users.size());
        assertEquals(INSTITUTION_ADMIN_SUB, users.getFirst().getEduPersonPrincipalName());
    }

    @Test
    void msAcceptReturn() throws Exception {
        super.stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", GUEST_SUB);
        super.stubForUpdateGraphUser(GUEST_SUB);
        super.stubForManageProviderById(EntityType.PROVISIONING, "9");

        User user = userRepository.findBySubIgnoreCase(GUEST_SUB).orElseThrow(() -> new NotFoundException("User not found"));
        given().redirects()
                .follow(false)
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .pathParams("manageId", "9")
                .pathParams("userId", user.getId())
                .get("/api/v1/users/ms-accept-return/{manageId}/{userId}")
                .then()
                .statusCode(302)
                .header("Location", "http://localhost:4000/profile");
        verify(1, patchRequestedFor(urlPathEqualTo("/graph/users")));
    }

    @Test
    void msAcceptReturnLoginRequired() throws Exception {
        super.stubForUpdateGraphUser(GUEST_SUB);
        super.stubForManageProviderById(EntityType.PROVISIONING, "9");

        User user = userRepository.findBySubIgnoreCase(GUEST_SUB).orElseThrow(() -> new NotFoundException("User not found"));
        String path = "/api/v1/users/ms-accept-return/9/" + user.getId();
        given().redirects()
                .follow(false)
                .when()
                .get(path)
                .then()
                .statusCode(302)
                .header("Location", "http://localhost:" + this.port + "/oauth2/authorization/oidcng");
        verify(0, anyRequestedFor(urlPathEqualTo("/graph/users")));

        //After the login the user is redirected to the callback again
        super.stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow(path, GUEST_SUB);
        assertTrue(accessCookieFilter.apiURL().contains(path));
    }

    @Test
    void msAcceptReturnOtherUser() throws Exception {
        super.stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        super.stubForUpdateGraphUser(GUEST_SUB);
        super.stubForManageProviderById(EntityType.PROVISIONING, "9");

        User user = userRepository.findBySubIgnoreCase(GUEST_SUB).orElseThrow(() -> new NotFoundException("User not found"));
        //Other user and unknown user
        for (Long userId : List.of(user.getId(), 99999999L)) {
            given().redirects()
                    .follow(false)
                    .when()
                    .filter(accessCookieFilter.cookieFilter())
                    .pathParams("manageId", "9")
                    .pathParams("userId", userId)
                    .get("/api/v1/users/ms-accept-return/{manageId}/{userId}")
                    .then()
                    .statusCode(403);
        }
        verify(0, anyRequestedFor(urlPathEqualTo("/graph/users")));
    }

    @Test
    void msAcceptReturnNotProvisioned() throws Exception {
        super.stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        User user = userRepository.findBySubIgnoreCase(INVITER_SUB).orElseThrow(() -> new NotFoundException("User not found"));
        given().redirects()
                .follow(false)
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .pathParams("manageId", "unknown")
                .pathParams("userId", user.getId())
                .get("/api/v1/users/ms-accept-return/{manageId}/{userId}")
                .then()
                .statusCode(302)
                .header("Location", "http://localhost:4000/profile");
        verify(0, anyRequestedFor(urlPathEqualTo("/graph/users")));
    }

    @Test
    void logout() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/logout")
                .then()
                .statusCode(200);

        String location = given()
                .redirects()
                .follow(false)
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/login")
                .header("Location");
        assertEquals("http://localhost:" + port + "/oauth2/authorization/oidcng", location);
    }

    @Test
    void logoutUnauthenticated() {
        given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/logout")
                .then()
                .statusCode(200);

        String location = given()
                .redirects()
                .follow(false)
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/login")
                .header("Location");
        assertEquals("http://localhost:" + port + "/oauth2/authorization/oidcng", location);
    }

    @Test
    void error() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(Map.of("error", "trouble"))
                .post("/api/v1/users/error")
                .then()
                .statusCode(201);
    }

    @Test
    void meUpdateScim() throws Exception {
        User user = userRepository.findBySubIgnoreCase(GUEST_SUB).get();
        String remoteScimIdentifier = UUID.randomUUID().toString();
        RemoteProvisionedUser remoteProvisionedUser = new RemoteProvisionedUser(user, remoteScimIdentifier, "7");
        remoteProvisionedUserRepository.save(remoteProvisionedUser);

        super.stubForManageProvisioning(List.of("1", "4", "5"));
        super.stubForProvisionEduID(UUID.randomUUID().toString());
        super.stubForUpdateScimUser();

        //This will trigger the SCIM update request, see CustomOidcUserService#loadUser
        openIDConnectFlow("/api/v1/users/login", GUEST_SUB);

        List<LoggedRequest> loggedRequests = findAll(putRequestedFor(urlPathMatching("/api/scim/v2/Users/(.*)")));

        assertEquals(1, loggedRequests.size());
        Map<String, Object> userRequest = objectMapper.readValue(loggedRequests.get(0).getBodyAsString(), Map.class);
        assertEquals(remoteScimIdentifier, userRequest.get("id"));
    }

}