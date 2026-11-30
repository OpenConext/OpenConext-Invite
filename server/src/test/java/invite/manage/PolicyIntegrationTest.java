package invite.manage;

import invite.AbstractTest;
import invite.AccessCookieFilter;
import invite.model.Role;
import invite.model.RoleRequest;
import invite.provision.scim.GroupURN;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.notContaining;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PolicyIntegrationTest extends AbstractTest {

    private static final String POLICY_PUT_PATH = "/manage/api/internal/metadata";

    @Test
    void createAndDeleteRoleUpdatesPolicy() throws Exception {
        stubForManageProvisioning(List.of());
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/login", SUPER_SUB);
        RoleRequest roleRequest = new RoleRequest(
                "Storage PDP",
                "Storage PDP desc",
                365,
                null,
                false,
                false,
                true,
                "ad93daef-0911-e511-80d0-005056956c1a",
                "From me",
                null,
                application("3", EntityType.SAML20_SP));

        stubForManagerProvidersByIdIn(EntityType.SAML20_SP, List.of("3"));
        stubForManageProvisioning(List.of("3"));
        stubForManageProviderById(EntityType.SAML20_SP, "3");
        Map<String, Object> policy = localManage.policiesByServiceProviders(List.of("https://storage")).getFirst();
        stubForPolicies(policy);
        stubForPolicyUpdate();

        Map result = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .body(roleRequest)
                .post("/api/v1/roles")
                .as(Map.class);
        assertNotNull(result.get("id"));

        Role role = roleRepository.findById(Long.valueOf((Integer) result.get("id"))).get();
        String urn = GroupURN.urnFromRole("urn:mace:surf.nl:test.surfaccess.nl", role);
        verify(1, putRequestedFor(urlPathMatching(POLICY_PUT_PATH))
                .withRequestBody(containing(urn))
                .withRequestBody(containing("\"id\":\"3\"")));

        //Now Manage returns the policy including the new role urn
        stubForPolicies(withUrn(policy, urn));
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .contentType(ContentType.JSON)
                .pathParams("id", role.getId())
                .delete("/api/v1/roles/{id}")
                .then()
                .statusCode(204);
        verify(1, putRequestedFor(urlPathMatching(POLICY_PUT_PATH))
                .withRequestBody(notContaining(urn))
                .withRequestBody(containing("removed role Storage PDP")));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> withUrn(Map<String, Object> policy, String urn) {
        Map<String, Object> data = new HashMap<>((Map<String, Object>) policy.get("data"));
        List<Map<String, Object>> attributes = new ArrayList<>((List<Map<String, Object>>) data.get("attributes"));
        Map<String, Object> attribute = new LinkedHashMap<>(attributes.getFirst());
        attribute.put("value", urn);
        attributes.add(attribute);
        data.put("attributes", attributes);
        Map<String, Object> result = new HashMap<>(policy);
        result.put("data", data);
        return result;
    }

    private void stubForPolicies(Map<String, Object> policy) throws Exception {
        stubFor(post(urlPathMatching("/manage/api/internal/rawSearch/policy")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(List.of(policy)))));
    }

    private void stubForPolicyUpdate() {
        stubFor(put(urlPathMatching(POLICY_PUT_PATH)).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody("{}")));
    }
}
