package invite.manage;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyEligibilityTest {

    private static final String PREFIX = "urn:mace:surf.nl:test.surfaccess.nl";
    private static final String SP = "https://storage";
    private static final String URN = PREFIX + ":1234:storage_users";

    @Test
    void eligible() {
        assertTrue(PolicyEligibility.isAutoManageable(policy(data -> {
        }), SP, PREFIX));
    }

    @Test
    void eligibleWithPlainStringServiceProviderIds() {
        assertTrue(PolicyEligibility.isAutoManageable(policy(data -> data.put("serviceProviderIds", List.of(SP))), SP, PREFIX));
    }

    @Test
    void eligibleWithIdentityProviderRestriction() {
        assertTrue(PolicyEligibility.isAutoManageable(policy(data ->
                data.put("identityProviderIds", List.of(Map.of("name", "https://idp")))), SP, PREFIX));
    }

    @Test
    void eligibleWithNonInviteGroupValue() {
        //See the test2 policy for _Cartesia, the value is a plain team name
        assertTrue(PolicyEligibility.isAutoManageable(policy(data -> data.put("attributes", List.of(
                Map.of("name", PolicyEligibility.GROUP_ATTRIBUTE, "value", "test", "groupID", 0, "negated", false, "index", 0)))), SP, PREFIX));
    }

    @Test
    void notEligible() {
        List<Consumer<Map<String, Object>>> mutations = List.of(
                data -> data.put("active", false),
                data -> data.put("type", "step"),
                data -> data.put("denyRule", true),
                data -> data.put("serviceProvidersNegated", true),
                data -> data.put("serviceProviderIds", List.of(Map.of("name", SP), Map.of("name", "https://other"))),
                data -> data.put("serviceProviderIds", List.of(Map.of("name", "https://other"))),
                data -> data.put("loas", List.of(Map.of("level", "http://test.surfconext.nl/assurance/loa2"))),
                data -> data.put("attributes", List.of()),
                data -> data.put("attributes", List.of(attribute("urn:mace:dir:attribute-def:isMemberOf", URN, false))),
                data -> data.put("attributes", List.of(attribute(PolicyEligibility.GROUP_ATTRIBUTE, URN, true))),
                data -> data.put("attributes", List.of(
                        attribute(PolicyEligibility.GROUP_ATTRIBUTE, URN, false),
                        attribute("urn:mace:dir:attribute-def:eduPersonAffiliation", "student", false)))
        );
        mutations.forEach(mutation -> assertFalse(PolicyEligibility.isAutoManageable(policy(mutation), SP, PREFIX)));
    }

    @Test
    void containsUrn() {
        Map<String, Object> policy = policy(data -> {
        });
        assertTrue(PolicyEligibility.containsUrn(policy, URN));
        assertFalse(PolicyEligibility.containsUrn(policy, PREFIX + ":5678:other"));
    }

    private Map<String, Object> policy(Consumer<Map<String, Object>> mutation) {
        Map<String, Object> data = new HashMap<>();
        data.put("active", true);
        data.put("type", "reg");
        data.put("denyRule", false);
        data.put("serviceProviderIds", List.of(Map.of("name", SP)));
        data.put("identityProviderIds", List.of());
        data.put("loas", List.of());
        data.put("attributes", new ArrayList<>(List.of(attribute(PolicyEligibility.GROUP_ATTRIBUTE, URN, false))));
        mutation.accept(data);
        return Map.of("_id", "1", "type", "policy", "data", data);
    }

    private Map<String, Object> attribute(String name, String value, boolean negated) {
        return Map.of("name", name, "value", value, "groupID", 0, "negated", negated);
    }
}
