package invite.manage;

import invite.model.Application;
import invite.model.Role;
import invite.provision.scim.GroupURN;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Keeps simple PdP policies in sync with the roles of the application, see #626 and {@link PolicyEligibility}.
 * Failures are logged and never propagated, a Manage / PdP outage must not break role management.
 */
@Service
public class PolicyService {

    private static final Log LOG = LogFactory.getLog(PolicyService.class);

    private final Manage manage;
    private final String groupUrnPrefix;
    private final boolean enabled;

    public PolicyService(Manage manage,
                         @Value("${voot.group_urn_domain}") String groupUrnPrefix,
                         @Value("${feature.enable-auto-pdp-policy:false}") boolean enabled) {
        this.manage = manage;
        this.groupUrnPrefix = groupUrnPrefix;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void syncRolePolicies(Role role, Collection<Application> previousApplications, Collection<Application> currentApplications) {
        if (!enabled) {
            return;
        }
        Set<String> previousManageIdentifiers = manageIdentifiers(previousApplications);
        Set<String> currentManageIdentifiers = manageIdentifiers(currentApplications);
        addRoleToPolicies(role, currentApplications.stream()
                .filter(application -> !previousManageIdentifiers.contains(application.getManageId()))
                .toList());
        removeRoleFromPolicies(role, previousApplications.stream()
                .filter(application -> !currentManageIdentifiers.contains(application.getManageId()))
                .toList());
    }

    public void addRoleToPolicies(Role role, Collection<Application> applications) {
        updatePolicies(role, applications, true);
    }

    public void removeRoleFromPolicies(Role role, Collection<Application> applications) {
        updatePolicies(role, applications, false);
    }

    /**
     * Adds a summary of the PdP policies of each application to the applicationMaps of the role,
     * {@link Manage#addManageMetaData(List)} must have been called before.
     */
    public Role addPolicySummaries(Role role) {
        if (!enabled || CollectionUtils.isEmpty(role.getApplicationMaps())) {
            return role;
        }
        String urn = GroupURN.urnFromRole(groupUrnPrefix, role);
        role.getApplicationMaps().forEach(applicationMap -> {
            String entityId = (String) applicationMap.get("entityid");
            if (!StringUtils.hasText(entityId)) {
                return;
            }
            try {
                List<Map<String, Object>> policies = policies(entityId);
                applicationMap.put("policies", policies.stream()
                        .map(policy -> policySummary(policy, entityId, urn))
                        .toList());
            } catch (RuntimeException e) {
                LOG.error(String.format("Error retrieving policies for %s", entityId), e);
            }
        });
        return role;
    }

    private Map<String, Object> policySummary(Map<String, Object> policy, String entityId, String urn) {
        Map<String, Object> data = PolicyEligibility.data(policy);
        Map<String, Object> summary = new HashMap<>();
        summary.put("id", policy.getOrDefault("id", policy.get("_id")));
        summary.put("name", data.get("name"));
        summary.put("description", data.get("description"));
        summary.put("active", Boolean.TRUE.equals(data.get("active")));
        summary.put("autoManaged", PolicyEligibility.isAutoManageable(policy, entityId, groupUrnPrefix));
        summary.put("containsRole", PolicyEligibility.containsUrn(policy, urn));
        return summary;
    }

    private void updatePolicies(Role role, Collection<Application> applications, boolean add) {
        if (!enabled || CollectionUtils.isEmpty(applications)) {
            return;
        }
        String urn = GroupURN.urnFromRole(groupUrnPrefix, role);
        if (!PolicyEligibility.isInviteUrn(urn, groupUrnPrefix)) {
            //CRM and Teams roles have a different urn and are never added to policies
            LOG.debug(String.format("Not updating policies for role %s with urn %s", role.getName(), urn));
            return;
        }
        applications.forEach(application -> {
            try {
                Map<String, Object> provider = manage.providerById(application.getManageType(), application.getManageId());
                String entityId = provider != null ? (String) provider.get("entityid") : null;
                if (!StringUtils.hasText(entityId)) {
                    return;
                }
                policies(entityId).stream()
                        .filter(policy -> PolicyEligibility.isAutoManageable(policy, entityId, groupUrnPrefix))
                        .forEach(policy -> updatePolicy(policy, role, urn, add));
            } catch (RuntimeException e) {
                LOG.error(String.format("Error updating policies for role %s and application %s",
                        role.getName(), application.getManageId()), e);
            }
        });
    }

    private List<Map<String, Object>> policies(String entityId) {
        List<Map<String, Object>> policies = manage.policiesByServiceProviders(List.of(entityId));
        return policies != null ? policies : List.of();
    }

    private void updatePolicy(Map<String, Object> policy, Role role, String urn, boolean add) {
        Map<String, Object> data = new LinkedHashMap<>(PolicyEligibility.data(policy));
        List<Map<String, Object>> attributes = new ArrayList<>(PolicyEligibility.attributes(data).stream()
                .map(attribute -> (Map<String, Object>) new LinkedHashMap<>(attribute))
                .toList());
        boolean containsUrn = PolicyEligibility.containsUrn(policy, urn);
        String policyName = (String) data.get("name");
        if (add) {
            if (containsUrn) {
                return;
            }
            Map<String, Object> attribute = new LinkedHashMap<>();
            attribute.put("name", PolicyEligibility.GROUP_ATTRIBUTE);
            attribute.put("value", urn);
            attribute.put("groupID", attributes.getFirst().getOrDefault("groupID", 0));
            attribute.put("negated", false);
            attributes.add(attribute);
        } else {
            if (!containsUrn) {
                return;
            }
            attributes.removeIf(attribute -> urn.equals(attribute.get("value")));
            if (attributes.isEmpty()) {
                //Removing the last attribute would either invalidate the policy or open up the application for everyone
                LOG.warn(String.format("Not removing urn %s from policy %s as it is the last attribute", urn, policyName));
                return;
            }
        }
        reIndex(attributes);
        data.put("attributes", attributes);
        data.put("revisionnote", String.format("Automatically %s role %s by SURFconext Invite",
                add ? "added" : "removed", role.getName()));
        Map<String, Object> updatedPolicy = new LinkedHashMap<>(policy);
        updatedPolicy.put("data", data);
        //rawSearch returns the Mongo "_id", but Manage expects the "id" for an update
        updatedPolicy.putIfAbsent("id", policy.get("_id"));
        try {
            manage.updatePolicy(updatedPolicy);
            LOG.info(String.format("%s urn %s %s policy %s", add ? "Added" : "Removed", urn, add ? "to" : "from", policyName));
        } catch (RuntimeException e) {
            LOG.error(String.format("Error updating policy %s for role %s", policyName, role.getName()), e);
        }
    }

    private void reIndex(List<Map<String, Object>> attributes) {
        if (attributes.stream().anyMatch(attribute -> attribute.containsKey("index"))) {
            for (int i = 0; i < attributes.size(); i++) {
                attributes.get(i).put("index", i);
            }
        }
    }

    private Set<String> manageIdentifiers(Collection<Application> applications) {
        return applications.stream().map(Application::getManageId).collect(Collectors.toSet());
    }
}
