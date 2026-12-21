package invite.api;

import invite.AbstractTest;
import invite.AccessCookieFilter;
import invite.DefaultPage;
import invite.exception.NotFoundException;
import invite.manage.EntityType;
import invite.model.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import io.restassured.common.mapper.TypeRef;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static invite.security.SecurityConfig.API_TOKEN_HEADER;
import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static io.restassured.RestAssured.given;
import static java.util.Collections.emptyList;
import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("unchecked")
class InvitationControllerTest extends AbstractTest {

    @Test
    void getInvitation() throws JsonProcessingException {
        super.stubForManageProviderByEntityID(EntityType.OIDC10_RP, "https://calendar");

        Invitation invitation = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("hash", Authority.GUEST.name())
                .get("/api/v1/invitations/public")
                .as(Invitation.class);

        Role role = invitation.getRoles().iterator().next().getRole();
        assertEquals("Mail", role.getName());
        Map<String, Object> application = role.getApplicationMaps().get(0);
        assertEquals("Calendar EN", application.get("name:en"));
    }

    @Test
    void getInvitationAlreadyAccepted() {
        Invitation invitation = invitationRepository.findByHash(Authority.GUEST.name())
                .orElseThrow(() -> new NotFoundException("Invitation not found"));
        invitation.setStatus(Status.ACCEPTED);
        invitationRepository.save(invitation);
        given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("hash", Authority.GUEST.name())
                .get("/api/v1/invitations/public")
                .then()
                .statusCode(409);
    }

    @Test
    void newInvitation() throws Exception {
        //Because the user is changed and provisionings are queried
        stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", MANAGE_SUB);

        stubForManageProviderById(EntityType.SAML20_SP, "1");

        List<Long> roleIdentifiers = roleRepository.findByApplicationUsagesApplicationManageId("1").stream()
                .map(Role::getId)
                .toList();
        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.GUEST,
                "Message",
                Language.en,
                true,
                false,
                null,
                false,
                false,
                List.of("new@new.nl"),
                List.of(new Invite("new2@new.nl", "placeholder-1")),
                roleIdentifiers,
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        Map<String, Object> results = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/v1/invitations")
                .as(new TypeRef<>() {
                });
        assertEquals(201, results.get("status"));
        assertEquals(2, ((List) results.get("recipientInvitationURLs")).size());
    }

    @Test
    void invitationForCrmRoleNotAllowed() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", MANAGE_SUB);
        Role research = roleRepository.findByName("Research").get();
        research.setCrmRoleId(UUID.randomUUID().toString());
        roleRepository.save(research);

        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.GUEST,
                "Message",
                Language.en,
                true,
                false,
                null,
                false,
                false,
                List.of("new@new.nl"),
                List.of(new Invite("new2@new.nl", "placeholder-1")),
                List.of(research.getId()),
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/v1/invitations")
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value());
    }

    @Test
    void newInvitationNL() throws Exception {
        //Because the user is changed and provisionings are queried
        stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", MANAGE_SUB);

        stubForManageProviderById(EntityType.SAML20_SP, "1");

        List<Long> roleIdentifiers = roleRepository.findByApplicationUsagesApplicationManageId("1").stream()
                .map(Role::getId)
                .toList();
        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.GUEST,
                "Message",
                Language.nl,
                true,
                false,
                null,
                false,
                false,
                List.of("new@new.nl"),
                List.of(new Invite("new2@new.nl", "placeholder-1")),
                roleIdentifiers,
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        Map<String, Object> results = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/v1/invitations")
                .as(new TypeRef<>() {
                });
        assertEquals(201, results.get("status"));
        assertEquals(2, ((List) results.get("recipientInvitationURLs")).size());
    }

    @Test
    void newInvitationEmptyRoles() throws Exception {
        //Because the user is changed and provisionings are queried
        stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", MANAGE_SUB);

        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.INVITER,
                "Message",
                Language.en,
                true,
                false,
                null,
                false,
                false,
                List.of("new@new.nl"),
                List.of(),
                emptyList(),
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/v1/invitations")
                .then()
                .statusCode(409);
    }

    @Test
    void newInvitationWithInvitationUrls() throws Exception {
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);

        List<Long> roleIdentifiers = roleRepository.findByApplicationUsagesApplicationManageId("1").stream()
                .map(Role::getId)
                .toList();

        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.GUEST,
                "Message",
                Language.en,
                true,
                false,
                null,
                false,
                true,
                List.of("new@new.nl"),
                List.of(),
                roleIdentifiers,
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        InvitationResponse invitationResponse = given()
                .when()
                .accept(ContentType.JSON)
                .header(API_TOKEN_HEADER, API_TOKEN_HASH)
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/external/v1/invitations")
                .as(new TypeRef<>() {
                });
        assertEquals(201, invitationResponse.getStatus());
        List<RecipientInvitationURL> recipientInvitationURLs = invitationResponse.getRecipientInvitationURLs();
        assertEquals(1, recipientInvitationURLs.size());
        RecipientInvitationURL recipientInvitationURL = recipientInvitationURLs.getFirst();
        assertEquals("new@new.nl", recipientInvitationURL.getRecipient());
        assertEquals(1, invitationResponse.getInvitationIdentifiers().size());

        Invitation example = new Invitation();
        example.setEmail(recipientInvitationURL.getRecipient());
        example.setEnforceEmailEquality(true);
        Invitation invitation = invitationRepository.findOne(Example.of(example)).get();
        assertEquals(String.format("http://localhost:4000/invitation/accept?hash=%s", invitation.getHash()), recipientInvitationURL.getInvitationURL());
    }

    @Test
    void newInvitationWithInternalPlaceHolderIdentifiers() throws Exception {
        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);

        List<Long> roleIdentifiers = roleRepository.findByApplicationUsagesApplicationManageId("1").stream()
                .map(Role::getId)
                .toList();

        String internalPlaceholderIdentifier = UUID.randomUUID().toString();
        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.GUEST,
                "Message",
                Language.en,
                true,
                false,
                null,
                false,
                true,
                null,
                List.of(new Invite("test@external.com", internalPlaceholderIdentifier),
                        new Invite("tes2t@external.com", internalPlaceholderIdentifier)),
                roleIdentifiers,
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        InvitationResponse invitationResponse = given()
                .when()
                .accept(ContentType.JSON)
                .header(API_TOKEN_HEADER, API_TOKEN_HASH)
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/external/v1/invitations")
                .as(new TypeRef<>() {
                });
        assertEquals(201, invitationResponse.getStatus());
        List<RecipientInvitationURL> recipientInvitationURLs = invitationResponse.getRecipientInvitationURLs();
        assertEquals(2, recipientInvitationURLs.size());
    }

    @Test
    void accept() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "user@new.com");
        String hash = Authority.GUEST.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();

        stubForManageProvisioning(List.of("5"));
        stubForCreateScimUser();
        stubForCreateScimRole();
        stubForUpdateScimRole();

        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(201);
        User user = userRepository.findBySubIgnoreCase("user@new.com").get();
        assertEquals(1, user.getUserRoles().size());
        //one role provisioned to 1 remote SCIM
        assertEquals(1, remoteProvisionedGroupRepository.count());
        //one user provisioned to 1 remote SCIM - the invitee. The one existing user is not provisioned because only Guests are provisioned
        assertEquals(1, remoteProvisionedUserRepository.count());
    }

    @Test
    void acceptForExpiredUserRole() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", GUEST_SUB);
        expireUserRoles(GUEST_SUB, 10, true);
        Long userRoleId = findUserRole(GUEST_SUB, "Research").getId();

        //Invitation for the Research role
        String hash = Authority.MANAGER.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();
        invitation.setIntendedAuthority(Authority.GUEST);
        invitationRepository.save(invitation);

        stubForManageProvisioning(List.of("4"));
        stubForCreateScimUser();
        stubForCreateScimRole();
        stubForUpdateScimRolePatch();

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(new AcceptInvitation(hash, invitation.getId()))
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(201);

        User user = userRepository.findBySubIgnoreCase(GUEST_SUB).get();
        assertEquals(3, user.getUserRoles().size());
        UserRole userRole = findUserRole(GUEST_SUB, "Research");
        assertEquals(userRoleId, userRole.getId());
        assertFalse(userRole.isExpired());
        assertFalse(userRole.isDeprovisioned());
        assertEquals(0, userRole.getExpiryNotifications());
        assertTrue(remoteProvisionedUserRepository.findByManageProvisioningIdAndUser("8", user).isPresent());
        assertEquals(1, findAll(patchRequestedFor(urlPathMatching("/api/scim/v2/Groups/(.*)"))).size());
    }

    @Test
    void acceptWithCRMConstraint() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", KB_USER_SUB);

        String hash = Authority.GUEST.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();
        invitation.setCrmOrganisationId(UUID.randomUUID().toString());
        invitation.setCrmContactId(CRM_CONTACT_ID);
        invitationRepository.save(invitation);

        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(HttpStatus.NOT_ACCEPTABLE.value());
    }

    @Test
    void acceptWithCRMConstraintDuplicateProfile() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", GUEST_SUB);

        String hash = Authority.GUEST.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();
        invitation.setCrmOrganisationId(CRM_ORGANIZATION_ID);
        invitation.setCrmContactId(CRM_CONTACT_ID);
        invitationRepository.save(invitation);

        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void acceptGraph() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "graph@new.com");
        Invitation invitation = invitationRepository.findByHash(GRAPH_INVITATION_HASH).get();

        stubForManageProvisioning(List.of("2"));
        stubForCreateGraphUser();

        AcceptInvitation acceptInvitation = new AcceptInvitation(GRAPH_INVITATION_HASH, invitation.getId());
        Map<String, String> results = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .as(new TypeRef<>() {
                });
        assertEquals("https://www.google.com", results.get("inviteRedeemUrl"));

        User user = userRepository.findBySubIgnoreCase("graph@new.com").get();
        //The redirect URL must point to the callback in the UserController
        verify(postRequestedFor(urlPathEqualTo("/graph/users"))
                .withRequestBody(matchingJsonPath("$.inviteRedirectUrl",
                        matching(".*/api/v1/users/ms-accept-return/[^/]+/" + user.getId()))));
        assertEquals(1, user.getUserRoles().size());
        //no roles provisioned to GRAPH
        assertEquals(0, remoteProvisionedGroupRepository.count());
        //one user provisioned to 1 remote GRAPH
        assertEquals(1, remoteProvisionedUserRepository.count());
    }

    @Test
    void acceptGraphWithInvalidAliasMail() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "graph+damn@new.com");
        Invitation invitation = invitationRepository.findByHash(GRAPH_INVITATION_HASH).get();

        stubForManageProvisioning(List.of("2"));
        stubForCreateGraphUser();

        AcceptInvitation acceptInvitation = new AcceptInvitation(GRAPH_INVITATION_HASH, invitation.getId());
        Map<String, String> results = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .as(new TypeRef<>() {
                });
        assertEquals("true", results.get("errorResponse"));

        User user = userRepository.findBySubIgnoreCase("graph+damn@new.com").get();
        assertEquals(1, user.getUserRoles().size());
        //no roles provisioned to GRAPH
        assertEquals(0, remoteProvisionedGroupRepository.count());
        //no user provisioned to remote GRAPH because of MS error
        assertEquals(0, remoteProvisionedUserRepository.count());
    }

    @Test
    void acceptForUpgradingExistingUserRole() throws Exception {
        User beforeAcceptUser = userRepository.findBySubIgnoreCase(GUEST_SUB).get();
        Authority authority = beforeAcceptUser.getUserRoles().stream()
                .filter(userRole -> userRole.getRole().getName().equals("Research"))
                .findFirst().get().getAuthority();
        assertEquals(Authority.GUEST, authority);

        super.stubForProvisionEduID(UUID.randomUUID().toString());
        //Because the user is changed and provisionings are queried
        stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", GUEST_SUB);
        String hash = Authority.MANAGER.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();

        stubForManageProvisioning(List.of("5"));
        stubForCreateScimUser();
        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(201);
        User user = userRepository.findBySubIgnoreCase(GUEST_SUB).get();
        UserRole researchRole = user.getUserRoles().stream()
                .filter(userRole -> userRole.getRole().getName().equals("Research"))
                .findFirst().get();
        Authority upgradedAuthority = researchRole.getAuthority();
        assertEquals(Authority.MANAGER, upgradedAuthority);
        assertTrue(researchRole.isGuestRoleIncluded());
    }

    @Test
    void acceptEmailInequality() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "does@not.match");
        String hash = Authority.INVITER.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();

        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(412);
    }

    @Test
    void acceptInvitationAlreadyAccepted() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "does@not.match");
        String hash = Authority.INVITER.name();
        Invitation invitation = updateInvitationStatus(hash, Status.ACCEPTED);

        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(409);
    }

    @Test
    void deleteInvitation() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Invitation invitation = invitationRepository.findByHash(Authority.GUEST.name()).get();
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .pathParam("id", invitation.getId())
                .delete("/api/v1/invitations/{id}")
                .then()
                .statusCode(204);

        assertFalse(invitationRepository.findByHash(Authority.GUEST.name()).isPresent());
    }

    @Test
    void deleteRolelessInvitationOfOtherInstitution() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);
        Invitation invitation = invitationRepository.findByHash(Authority.APPLICATION_MANAGER.name()).get();
        assertTrue(invitation.getRoles().isEmpty());
        invitation.setOrganizationGUID("other-institution-guid");
        invitationRepository.save(invitation);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .pathParam("id", invitation.getId())
                .delete("/api/v1/invitations/{id}")
                .then()
                .statusCode(403);
        assertTrue(invitationRepository.findByHash(Authority.APPLICATION_MANAGER.name()).isPresent());

        invitation.setOrganizationGUID(ORGANISATION_GUID);
        invitationRepository.save(invitation);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .pathParam("id", invitation.getId())
                .delete("/api/v1/invitations/{id}")
                .then()
                .statusCode(204);
    }

    private Invitation updateInvitationStatus(String hash, Status status) {
        Invitation invitation = invitationRepository.findByHash(hash).get();
        invitation.setStatus(status);
        invitationRepository.save(invitation);
        return invitation;
    }

    @Test
    void acceptInvitationIdMatch() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "does@not.match");
        String hash = Authority.INVITER.name();
        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, 0L);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(404);
    }

    @Test
    void acceptInvitationExpired() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "does@not.match");
        String hash = Authority.INVITER.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();
        invitation.setExpiryDate(Instant.now().minus(5, ChronoUnit.DAYS));
        invitationRepository.save(invitation);

        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(410);
    }

    @Test
    void acceptInvitationUserTimeOut() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "inviter@new.com");
        String hash = Authority.INVITER.name();
        Invitation invitation = invitationRepository.findByHash(hash).get();

        stubForCreateScimUser();
        stubForCreateScimRole();
        stubForUpdateScimRole();

        super.stubForManageProvisioning(List.of("5"));

        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        Map<String, Object> results = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .as(new TypeRef<>() {
                });
        assertEquals(300, results.get("userWaitTime"));
        assertEquals("Calendar", results.get("role"));
    }

    @Test
    void acceptPatch() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "new@prov.com");
        Map res = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/config")
                .as(Map.class);
        assertFalse((Boolean) res.get("authenticated"));

        Invitation invitation = invitationRepository.findByHash(Authority.GUEST.name()).get();

        stubForManageProvisioning(List.of("4"));
        stubForCreateScimUser();
        stubForCreateScimRole();
        stubForUpdateScimRolePatch();

        AcceptInvitation acceptInvitation = new AcceptInvitation(Authority.GUEST.name(), invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(201);
        User user = userRepository.findBySubIgnoreCase("new@prov.com").get();
        assertEquals(1, user.getUserRoles().size());
        //One role provisioned to 1 remote SCIM
        assertEquals(1, remoteProvisionedGroupRepository.count());
        //One user provisioned to 1 remote SCIM
        assertEquals(1, remoteProvisionedUserRepository.count());
    }

    @Test
    void acceptPatchForDifferentScimIdentifier() throws Exception {
        String subjectId = "subject@example.com";
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "new@prov.com",
                m -> {
                    m.put("subject_id", subjectId);
                    m.put("eduperson_principal_name", "eppn@example.com");
                    return m;
                });
        Invitation invitation = invitationRepository.findByHash(Authority.GUEST.name()).get();
        //Provisioning with an application(id=4) has the '' as scim_user_identifier
        stubForManageProvisioning(List.of("4"));
        stubForCreateScimUser();
        stubForCreateScimRole();
        stubForUpdateScimRolePatch();

        AcceptInvitation acceptInvitation = new AcceptInvitation(Authority.GUEST.name(), invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(201);
        //Now assert the correct scim_identifier was used
        List<LoggedRequest> requests = findAll(postRequestedFor(urlPathMatching("/api/scim/v2/Users")));
        assertEquals(1, requests.size());

        Map<String, Object> request = objectMapper.readValue(requests.get(0).getBodyAsString(), new TypeReference<>() {
        });
        assertEquals(subjectId, request.get("userName"));
        assertEquals(subjectId, request.get("externalId"));
    }

    @Test
    void acceptInstitutionAdmin() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", "user@new.com");
        Invitation invitation = invitationRepository.findByHash(INSTITUTION_ADMIN_INVITATION_HASH).get();

        super.stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);

        AcceptInvitation acceptInvitation = new AcceptInvitation(INSTITUTION_ADMIN_INVITATION_HASH, invitation.getId());
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(201);

        User user = userRepository.findBySubIgnoreCase("user@new.com").get();
        assertTrue(user.isInstitutionAdmin());
        assertEquals(ORGANISATION_GUID, user.getOrganizationGUID());

        User me = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/users/me")
                .as(User.class);
        assertTrue(me.isInstitutionAdmin());
        assertEquals(ORGANISATION_GUID, me.getOrganizationGUID());
        assertEquals(5, me.getApplications().size());
        assertEquals("https://mock-idp", me.getInstitution().get("entityid"));
    }

    @Test
    void byRole() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Role mail = roleRepository.findByName("Mail").get();
        List<Invitation> invitations = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("roleId", mail.getId())
                .get("/api/v1/invitations/roles/{roleId}")
                .as(new TypeRef<>() {
                });
        assertEquals(2, invitations.size());
    }

    @Test
    void all() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);
        List<Invitation> invitations = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/all")
                .as(new TypeRef<>() {
                });
        assertEquals(7, invitations.size());
    }

    @Test
    void mine() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        stubForManageProviderById(EntityType.SAML20_SP, "1");

        List<Invitation> invitations = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/mine")
                .as(new TypeRef<>() {
                });
        assertEquals(3, invitations.size());
    }

    @Test
    void allByInviterNotAllowed() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/all")
                .then()
                .statusCode(403);
    }

    @Test
    void eduIDRequiredLoginNotOnlyForGuests() throws Exception {
        Invitation invitation = invitationRepository.findByHash(Authority.INVITER.name()).get();
        invitation.setEduIDOnly(true);
        invitation.setIntendedAuthority(Authority.GUEST);
        invitationRepository.save(invitation);

        openIDConnectFlow(
                "/api/v1/users/login?force=true&hash=" + Authority.INVITER.name(),
                "urn:collab:person:example.com:admin",
                authorizationUrl -> {
                    MultiValueMap<String, String> queryParams = UriComponentsBuilder.fromUriString(authorizationUrl).build().getQueryParams();
                    assertTrue(queryParams.containsKey("login_hint"));
                },
                m -> m);
    }

    @Test
    void newInvitationInvalidEmail() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);

        List<Long> roleIdentifiers = roleRepository.search("Calendar", 1)
                .stream()
                .map(Role::getId)
                .toList();
        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.GUEST,
                "Message",
                Language.en,
                true,
                false,
                null,
                false,
                false,
                List.of("nope"),
                List.of(),
                roleIdentifiers,
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        Map<String, Object> results = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/v1/invitations")
                .as(new TypeRef<>() {
                });
        assertEquals(201, results.get("status"));
        assertEquals(0, ((List) results.get("recipientInvitationURLs")).size());
    }

    @Test
    void resendInviteMailExpirationDate() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Invitation invitation = invitationRepository.findByHash(Authority.GUEST.name()).get();
        invitation.setExpiryDate(Instant.now().minus(5, ChronoUnit.DAYS));
        invitationRepository.save(invitation);

        super.stubForManageProviderById(EntityType.OIDC10_RP, "5");
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .pathParam("id", invitation.getId())
                .put("/api/v1/invitations/{id}")
                .then()
                .statusCode(201);
        Invitation savedInvitation = invitationRepository.findByHash(Authority.GUEST.name()).get();
        assertTrue(savedInvitation.getExpiryDate().isAfter(Instant.now().plus(13, ChronoUnit.DAYS)));
    }

    @Test
    void resendInviteMailExpirationDateNL() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Invitation invitation = invitationRepository.findByHash(Authority.GUEST.name()).get();
        invitation.setExpiryDate(Instant.now().minus(5, ChronoUnit.DAYS));
        invitation.setLanguage(Language.nl);
        invitationRepository.save(invitation);

        super.stubForManageProviderById(EntityType.OIDC10_RP, "5");
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .pathParam("id", invitation.getId())
                .put("/api/v1/invitations/{id}")
                .then()
                .statusCode(201);
        Invitation savedInvitation = invitationRepository.findByHash(Authority.GUEST.name()).get();
        assertTrue(savedInvitation.getExpiryDate().isAfter(Instant.now().plus(13, ChronoUnit.DAYS)));
    }

    @Test
    void invitationsSearchSuperUser() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 3)
                .queryParam("sort", "email")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .as(new TypeRef<>() {
                });

        assertEquals(7, page.getTotalElements());

        List<Map<String, Object>> content = page.getContent();
        assertEquals(3, content.size());
        List<Map<String, Object>> invitations = content.stream().filter(m -> ((List<Map<String, Object>>) m.get("roles")).size() == 2)
                .toList();
        assertEquals(1, invitations.size());
    }

    @Test
    void invitationsSearchSuperUserWithKeyword() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("query", "invite")
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 3)
                .queryParam("sort", "created_at")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .as(new TypeRef<>() {
                });

        assertEquals(1, page.getTotalElements());
        List<Map<String, Object>> invitations = page.getContent();
        Map<String, Object> invitation = invitations.getFirst();
        List<String> actual = ((List<Map<String, Object>>) invitation.get("roles"))
                .stream()
                .map(m -> (String) m.get("name"))
                .sorted()
                .toList();
        assertEquals(List.of("Calendar", "Mail"), actual);
        assertEquals("inviter@new.com", invitation.get("email"));
        assertEquals("carl.doe@example.com", invitation.get("inviter_email"));
    }

    @Test
    void invitationsSearchSuperUserWithKeywordStrictMode() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("query", "in")
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 3)
                .queryParam("sort", "created_at")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .as(new TypeRef<>() {
                });

        assertEquals(2, page.getTotalElements());
        List<Map<String, Object>> invitations = page.getContent();
        assertEquals(2, invitations.size());
    }

    @Test
    void invitationsSearchInviter() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Role role = roleRepository.findByName("Calendar").get();

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("roleId", role.getId())
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 1)
                .queryParam("sort", "email")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .as(new TypeRef<>() {
                });

        assertEquals(1, page.getTotalElements());
        List<Map<String, Object>> invitations = page.getContent();
        assertEquals(1, invitations.size());

        Map<String, Object> invitation = invitations.getFirst();
        List<String> actual = ((List<Map<String, Object>>) invitation.get("roles"))
                .stream()
                .map(m -> (String) m.get("name"))
                .sorted()
                .toList();
        assertEquals(List.of("Calendar", "Mail"), actual);
    }

    @Test
    void invitationsSearchInviterStrictMode() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Role role = roleRepository.findByName("Calendar").get();

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("roleId", role.getId())
                .queryParam("query", "i")
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 1)
                .queryParam("sort", "email")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .as(new TypeRef<>() {
                });

        assertEquals(1, page.getTotalElements());
        List<Map<String, Object>> invitations = page.getContent();
        assertEquals(1, invitations.size());

        Map<String, Object> invitation = invitations.getFirst();
        List<String> actual = ((List<Map<String, Object>>) invitation.get("roles"))
                .stream()
                .map(m -> (String) m.get("name"))
                .sorted()
                .toList();
        assertEquals(List.of("Calendar", "Mail"), actual);
    }

    @Test
    void invitationsSearchInviterWithKeyword() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Role role = roleRepository.findByName("Calendar").get();

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("roleId", role.getId())
                .queryParam("query", "example")
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 3)
                .queryParam("sort", "name")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .as(new TypeRef<>() {
                });

        assertEquals(1, page.getTotalElements());
    }

    @Test
    void invitationsSearchInviterWithKeywordNoResults() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        Role role = roleRepository.findByName("Calendar").get();

        DefaultPage<Map<String, Object>> page = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("roleId", role.getId())
                .queryParam("query", "NOPE")
                .queryParam("pageNumber", 0)
                .queryParam("pageSize", 3)
                .queryParam("sort", "name")
                .queryParam("sortDirection", Sort.Direction.DESC.name())
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .as(new TypeRef<>() {
                });

        assertEquals(0, page.getTotalElements());
    }

    @Test
    void invitationsSearchInviterWithKeyword404() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INVITER_SUB);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .queryParam("roleId", 999)
                .contentType(ContentType.JSON)
                .get("/api/v1/invitations/search")
                .then()
                .statusCode(404);
    }

    @Test
    void newInvitationInstitutionAdmin() throws Exception {
        //Because the user is changed and provisionings are queried
        stubForManageProvidersAllowedByIdP(ORGANISATION_GUID);
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", INSTITUTION_ADMIN_SUB);

        stubForManageProviderById(EntityType.SAML20_SP, "1");

        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.INSTITUTION_ADMIN,
                "Message",
                Language.en,
                false,
                false,
                null,
                false,
                false,
                List.of("new@new.nl"),
                List.of(),
                emptyList(),
                List.of(),
                ORGANISATION_GUID,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        Map<String, Object> results = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/v1/invitations")
                .as(new TypeRef<>() {
                });
        assertEquals(201, results.get("status"));
        List recipientInvitationURLs = (List) results.get("recipientInvitationURLs");
        assertEquals(1, recipientInvitationURLs.size());
        //Now Accept the invitation with a new user
        String invitationURL = ((Map<String, String>) recipientInvitationURLs.getFirst()).get("invitationURL");
        MultiValueMap<String, String> queryParams = UriComponentsBuilder.fromUriString(invitationURL).build().getQueryParams();
        String hash = queryParams.getFirst("hash");
        Invitation invitation = invitationRepository.findByHash(hash).get();

        AccessCookieFilter guestAccessCookieFilter = openIDConnectFlow("/api/v1/users/login", "user@dodo.com");
        AcceptInvitation acceptInvitation = new AcceptInvitation(hash, invitation.getId());
        given()
                .when()
                .filter(guestAccessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(guestAccessCookieFilter.csrfToken().getHeaderName(), guestAccessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(acceptInvitation)
                .post("/api/v1/invitations/accept")
                .then()
                .statusCode(201);

        User user = userRepository.findBySubIgnoreCase("user@dodo.com").get();
        assertTrue(user.isInstitutionAdmin());
        assertTrue(user.isInstitutionAdminByInvite());
    }

    @Test
    void newInvitationWithUserToken() {
        List<Long> roleIdentifiers = List.of(roleRepository.findByName("Calendar").get().getId()) ;

        InvitationRequest invitationRequest = new InvitationRequest(
                Authority.GUEST,
                "Message",
                Language.en,
                false,
                false,
                null,
                false,
                true,
                List.of("new@new.nl"),
                List.of(),
                roleIdentifiers,
                List.of(),
                null,
                Instant.now().plus(365, ChronoUnit.DAYS),
                Instant.now().plus(12, ChronoUnit.DAYS));

        InvitationResponse invitationResponse = given()
                .when()
                .accept(ContentType.JSON)
                .header(API_TOKEN_HEADER, API_TOKEN_INVITER_USER_HASH)
                .contentType(ContentType.JSON)
                .body(invitationRequest)
                .post("/api/external/v1/invitations")
                .as(new TypeRef<>() {
                });
        assertEquals(201, invitationResponse.getStatus());
    }

}