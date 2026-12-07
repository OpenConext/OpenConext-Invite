package invite.provision.scim;

import com.fasterxml.jackson.core.type.TypeReference;
import invite.config.ObjectMapperHolder;
import invite.model.User;
import invite.provision.Provisioning;
import invite.provision.ProvisioningType;
import invite.provision.ScimUserIdentifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class UserRequestTest {

    private User user;

    @BeforeEach
    void beforeEach() {
        this.user = new User(Map.of(
                "sub", "sub",
                "eduperson_principal_name", "eduperson_principal_name",
                "schac_home_organization", "schac_home_organization",
                "email", "email",
                "subject_id", "subject_id",
                "eduid", "eduid",
                "uids", List.of("uid")
        ));
    }

    @Test
    void externalIdEduPersonPrincipalName() {
        Provisioning provisioning = getProvisioning(ScimUserIdentifier.eduperson_principal_name);
        UserRequest userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getUserName());
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getExternalId());
    }

    @Test
    void externalIdEduId() {
        Provisioning provisioning = getProvisioning(ScimUserIdentifier.eduID);
        UserRequest userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduId(), userRequest.getUserName());
        assertEquals(user.getEduId(), userRequest.getExternalId());

        ReflectionTestUtils.setField(user, "eduId", null);
        userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getUserName());
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getExternalId());
    }

    @Test
    void institutionalEduIDReplacesUserNameAndExternalId() {
        UserRequest userRequest = new UserRequest(user, getProvisioning(ScimUserIdentifier.eduID));
        userRequest.setInsitutionalEduID("institutional-eduid");
        assertEquals("institutional-eduid", userRequest.getUserName());
        assertEquals("institutional-eduid", userRequest.getExternalId());
    }

    @Test
    void institutionalEduIDDoesNotOverwriteInternalPlaceholderIdentifier() throws Exception {
        String placeholder = UUID.randomUUID().toString();
        user.setInternalPlaceholderIdentifier(placeholder);
        UserRequest userRequest = new UserRequest(user, getProvisioning(ScimUserIdentifier.eduID));
        userRequest.setInsitutionalEduID("institutional-eduid");
        assertEquals("institutional-eduid", userRequest.getUserName());
        assertEquals(placeholder, userRequest.getExternalId());

        String json = ObjectMapperHolder.objectMapper.writeValueAsString(userRequest);
        Map<String, Object> payload = ObjectMapperHolder.objectMapper.readValue(json, new TypeReference<>() {
        });
        assertEquals(placeholder, payload.get("externalId"));
        assertFalse(payload.containsKey("externalIdFromPlaceholder"));
    }

    @Test
    void externalIdEmail() {
        Provisioning provisioning = getProvisioning(ScimUserIdentifier.email);
        UserRequest userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEmail(), userRequest.getUserName());
        assertEquals(user.getEmail(), userRequest.getExternalId());

        ReflectionTestUtils.setField(user, "email", null);
        userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getUserName());
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getExternalId());
    }

    @Test
    void externalIdUid() {
        Provisioning provisioning = getProvisioning(ScimUserIdentifier.uids);
        UserRequest userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getUid(), userRequest.getUserName());
        assertEquals(user.getUid(), userRequest.getExternalId());

        ReflectionTestUtils.setField(user, "uid", null);
        userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getUserName());
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getExternalId());
    }

    @Test
    void externalIdSubjectId() {
        Provisioning provisioning = getProvisioning(ScimUserIdentifier.subject_id);
        UserRequest userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getSubjectId(), userRequest.getUserName());
        assertEquals(user.getSubjectId(), userRequest.getExternalId());

        ReflectionTestUtils.setField(user, "subjectId", null);
        userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getUserName());
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getExternalId());
    }

    @Test
    void externalIdDefault() {
        Provisioning provisioning = new Provisioning(Map.of(
                "provisioning_type", ProvisioningType.scim.name(),
                "scim_url", "http://localhost",
                "scim_user", "user",
                "scim_password", "secret"
        ));
        UserRequest userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getUserName());
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getExternalId());
    }

    @Test
    void externalIdAvoidNullPointer() {
        Provisioning provisioning = new Provisioning(Map.of(
                "provisioning_type", ProvisioningType.scim.name(),
                "scim_url", "http://localhost",
                "scim_user", "user",
                "scim_password", "secret"
        ));
        ReflectionTestUtils.setField(provisioning, "scimUserIdentifier", null);
        UserRequest userRequest = new UserRequest(user, provisioning);
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getUserName());
        assertEquals(user.getEduPersonPrincipalName(), userRequest.getExternalId());
    }

    @Test
    void enterpriseExtensionContainsSchacHomeOrganization() {
        UserRequest userRequest = new UserRequest(user, getProvisioning(ScimUserIdentifier.eduperson_principal_name));
        assertEquals(List.of("urn:ietf:params:scim:schemas:core:2.0:User", UserRequest.ENTERPRISE_EXTENSION_URN),
                userRequest.getSchemas());
        assertEquals(user.getSchacHomeOrganization(), userRequest.getEnterpriseUser().getOrganization());
    }

    @Test
    void enterpriseExtensionOmittedWithoutSchacHomeOrganization() {
        ReflectionTestUtils.setField(user, "schacHomeOrganization", null);
        UserRequest userRequest = new UserRequest(user, getProvisioning(ScimUserIdentifier.eduperson_principal_name));
        assertEquals(List.of("urn:ietf:params:scim:schemas:core:2.0:User", UserRequest.ENTERPRISE_EXTENSION_URN),
                userRequest.getSchemas());
        assertNull(userRequest.getEnterpriseUser());
    }

    @Test
    void serializedJsonContainsEnterpriseExtension() throws Exception {
        UserRequest userRequest = new UserRequest(user, getProvisioning(ScimUserIdentifier.eduperson_principal_name));
        String json = ObjectMapperHolder.objectMapper.writeValueAsString(userRequest);
        Map<String, Object> payload = ObjectMapperHolder.objectMapper.readValue(json, new TypeReference<>() {
        });
        assertEquals(List.of("urn:ietf:params:scim:schemas:core:2.0:User", UserRequest.ENTERPRISE_EXTENSION_URN),
                payload.get("schemas"));
        Map<String, Object> extension = (Map<String, Object>) payload.get(UserRequest.ENTERPRISE_EXTENSION_URN);
        assertEquals(user.getSchacHomeOrganization(), extension.get("organization"));
    }

    @Test
    void serializedJsonOmitsEnterpriseExtensionWithoutSchacHomeOrganization() throws Exception {
        ReflectionTestUtils.setField(user, "schacHomeOrganization", null);
        UserRequest userRequest = new UserRequest(user, getProvisioning(ScimUserIdentifier.eduperson_principal_name));
        String json = ObjectMapperHolder.objectMapper.writeValueAsString(userRequest);
        Map<String, Object> payload = ObjectMapperHolder.objectMapper.readValue(json, new TypeReference<>() {
        });
        assertFalse(payload.containsKey(UserRequest.ENTERPRISE_EXTENSION_URN));
    }

    @Test
    void emailTypeDefaultsToOther() {
        UserRequest userRequest = new UserRequest(user, getProvisioningWithEmailTypes(null));
        assertEmails(userRequest, "other");
        userRequest = new UserRequest(user, getProvisioningWithEmailTypes(List.of()));
        assertEmails(userRequest, "other");
    }

    @Test
    void emailTypeConfigured() {
        UserRequest userRequest = new UserRequest(user, getProvisioningWithEmailTypes(List.of("work")));
        assertEmails(userRequest, "work");
    }

    @Test
    void emailTypeSingleStringValue() {
        UserRequest userRequest = new UserRequest(user, getProvisioningWithEmailTypes("home"));
        assertEmails(userRequest, "home");
    }

    @Test
    void emailTypeMultiple() {
        UserRequest userRequest = new UserRequest(user, getProvisioningWithEmailTypes(List.of("other", "work", "work", "")));
        assertEmails(userRequest, "other", "work");
    }

    private void assertEmails(UserRequest userRequest, String... expectedTypes) {
        assertEquals(List.of(expectedTypes), userRequest.getEmails().stream().map(Email::getType).toList());
        userRequest.getEmails().forEach(email -> assertEquals(user.getEmail(), email.getValue()));
    }

    private Provisioning getProvisioningWithEmailTypes(Object emailTypes) {
        Map<String, Object> provider = new HashMap<>(Map.of(
                "provisioning_type", ProvisioningType.scim.name(),
                "scim_url", "http://localhost",
                "scim_user", "user",
                "scim_password", "secret"
        ));
        if (emailTypes != null) {
            provider.put("scim_email_type", emailTypes);
        }
        return new Provisioning(provider);
    }

    private Provisioning getProvisioning(ScimUserIdentifier scimUserIdentifier) {
        return new Provisioning(Map.of(
                "provisioning_type", ProvisioningType.scim.name(),
                "scim_url", "http://localhost",
                "scim_user", "user",
                "scim_password", "secret",
                "scim_user_identifier", scimUserIdentifier.name(),
                "institutionGuid", UUID.randomUUID().toString()
        ));
    }
}