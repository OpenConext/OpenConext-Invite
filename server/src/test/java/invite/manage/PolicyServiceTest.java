package invite.manage;

import com.fasterxml.jackson.databind.ObjectMapper;
import invite.model.Application;
import invite.model.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyServiceTest {

    private static final String PREFIX = "urn:mace:surf.nl:test.surfaccess.nl";
    private static final String STORAGE = "https://storage";
    private static final String EXISTING_URN = PREFIX + ":a6b8a1e2-0c3f-4b0e-9d3a-1f2e3d4c5b6a:storage_users";

    private LocalManage manage;
    private PolicyService policyService;
    private final Application storage = new Application("3", EntityType.SAML20_SP);
    private final Application wiki = new Application("1", EntityType.SAML20_SP);

    @BeforeEach
    void beforeEach() {
        manage = new LocalManage(new ObjectMapper());
        policyService = new PolicyService(manage, PREFIX, true);
    }

    @Test
    void addAndRemoveRole() {
        Role role = role("new_role");
        String urn = urn(role);

        policyService.addRoleToPolicies(role, List.of(storage));
        assertEquals(List.of(EXISTING_URN, urn), urns());
        assertTrue(revisionNote().contains("added"));

        //Idempotent
        policyService.addRoleToPolicies(role, List.of(storage));
        assertEquals(List.of(EXISTING_URN, urn), urns());

        policyService.removeRoleFromPolicies(role, List.of(storage));
        assertEquals(List.of(EXISTING_URN), urns());
        assertTrue(revisionNote().contains("removed"));
    }

    @Test
    void syncRolePolicies() {
        Role role = role("sync_role");
        policyService.syncRolePolicies(role, List.of(wiki), List.of(wiki, storage));
        assertEquals(List.of(EXISTING_URN, urn(role)), urns());

        policyService.syncRolePolicies(role, List.of(wiki, storage), List.of(wiki));
        assertEquals(List.of(EXISTING_URN), urns());
    }

    @Test
    void lastUrnIsNeverRemoved() {
        Role role = role("storage_users");
        role.setIdentifier("a6b8a1e2-0c3f-4b0e-9d3a-1f2e3d4c5b6a");
        assertEquals(EXISTING_URN, urn(role));

        policyService.removeRoleFromPolicies(role, List.of(storage));
        assertEquals(List.of(EXISTING_URN), urns());
    }

    @Test
    void disabled() {
        policyService = new PolicyService(manage, PREFIX, false);
        policyService.addRoleToPolicies(role("disabled"), List.of(storage));
        assertEquals(List.of(EXISTING_URN), urns());
    }

    @Test
    void crmRolesAreIgnored() {
        Role role = role("crm");
        role.setCrmRoleId("crm-id");
        role.setCrmRoleName("crm");
        policyService.addRoleToPolicies(role, List.of(storage));
        assertEquals(List.of(EXISTING_URN), urns());
    }

    @Test
    void ineligiblePoliciesAreNotChanged() {
        Map<String, Object> before = manage.policiesByServiceProviders(List.of("https://wiki")).getFirst();
        policyService.addRoleToPolicies(role("wiki_role"), List.of(wiki));
        assertEquals(before, manage.policiesByServiceProviders(List.of("https://wiki")).getFirst());
    }

    @Test
    void addPolicySummaries() {
        Role role = role("summary");
        manage.addManageMetaData(List.of(role));
        policyService.addPolicySummaries(role);
        List<Map<String, Object>> policies = (List<Map<String, Object>>) role.getApplicationMaps().getFirst().get("policies");
        assertEquals(1, policies.size());
        Map<String, Object> summary = policies.getFirst();
        assertEquals("Storage Invite Policy", summary.get("name"));
        assertEquals(true, summary.get("autoManaged"));
        assertEquals(false, summary.get("containsRole"));
        assertFalse(summary.containsKey("data"));
    }

    private Role role(String shortName) {
        Role role = new Role();
        role.setName(shortName);
        role.setShortName(shortName);
        role.setIdentifier(UUID.randomUUID().toString());
        role.setApplicationUsages(new java.util.HashSet<>(List.of(new invite.model.ApplicationUsage(storage, "https://landing"))));
        return role;
    }

    private String urn(Role role) {
        return String.format("%s:%s:%s", PREFIX, role.getIdentifier(), role.getShortName());
    }

    private Map<String, Object> storagePolicyData() {
        return PolicyEligibility.data(manage.policiesByServiceProviders(List.of(STORAGE)).getFirst());
    }

    private List<Object> urns() {
        return PolicyEligibility.attributes(storagePolicyData()).stream().map(attribute -> attribute.get("value")).toList();
    }

    private String revisionNote() {
        return (String) storagePolicyData().get("revisionnote");
    }
}
