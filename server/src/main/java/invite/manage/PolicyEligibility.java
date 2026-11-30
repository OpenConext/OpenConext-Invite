package invite.manage;

import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Determines whether a PdP policy is simple enough to be maintained automatically by Invite, see #626.
 * A policy is eligible when it is an active, regular (permit) policy for exactly one service provider, that only
 * grants access based on group membership using the 'urn:collab:group:surfteams.nl' (VOOT / Invite role) attribute.
 * The attribute values are not checked: existing values may be any group urn or team name.
 */
@SuppressWarnings("unchecked")
public final class PolicyEligibility {

    public static final String GROUP_ATTRIBUTE = "urn:collab:group:surfteams.nl";

    private PolicyEligibility() {
    }

    public static boolean isAutoManageable(Map<String, Object> policy, String spEntityId, String groupUrnPrefix) {
        if (CollectionUtils.isEmpty(policy) || !StringUtils.hasText(spEntityId) || !StringUtils.hasText(groupUrnPrefix)) {
            return false;
        }
        Map<String, Object> data = data(policy);
        if (!Boolean.TRUE.equals(data.get("active")) ||
                !"reg".equals(data.get("type")) ||
                Boolean.TRUE.equals(data.get("denyRule")) ||
                Boolean.TRUE.equals(data.get("serviceProvidersNegated"))) {
            return false;
        }
        List<String> serviceProviderEntityIds = serviceProviderEntityIds(data);
        if (serviceProviderEntityIds.size() != 1 || !spEntityId.equals(serviceProviderEntityIds.getFirst())) {
            return false;
        }
        if (data.get("loas") instanceof Collection<?> loas && !loas.isEmpty()) {
            return false;
        }
        List<Map<String, Object>> attributes = attributes(data);
        if (attributes.isEmpty()) {
            return false;
        }
        return attributes.stream().allMatch(attribute ->
                GROUP_ATTRIBUTE.equals(attribute.get("name")) &&
                        !Boolean.TRUE.equals(attribute.get("negated")));
    }

    public static boolean isInviteUrn(Object value, String groupUrnPrefix) {
        return value instanceof String urn && urn.startsWith(groupUrnPrefix + ":");
    }

    public static boolean containsUrn(Map<String, Object> policy, String urn) {
        return attributes(data(policy)).stream()
                .anyMatch(attribute -> GROUP_ATTRIBUTE.equals(attribute.get("name")) && Objects.equals(urn, attribute.get("value")));
    }

    public static Map<String, Object> data(Map<String, Object> policy) {
        return policy != null && policy.get("data") instanceof Map<?, ?> data ? (Map<String, Object>) data : Map.of();
    }

    public static List<Map<String, Object>> attributes(Map<String, Object> data) {
        return data.get("attributes") instanceof List<?> attributes ?
                attributes.stream().filter(Map.class::isInstance).map(m -> (Map<String, Object>) m).toList() : List.of();
    }

    // Manage stores {"name": entityId}, the PdP API uses plain strings
    public static List<String> serviceProviderEntityIds(Map<String, Object> data) {
        return data.get("serviceProviderIds") instanceof List<?> serviceProviderIds ?
                serviceProviderIds.stream()
                        .map(sp -> sp instanceof Map<?, ?> m ? m.get("name") : sp)
                        .filter(String.class::isInstance)
                        .map(String.class::cast)
                        .toList() : List.of();
    }
}
