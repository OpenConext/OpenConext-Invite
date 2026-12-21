package invite.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import invite.manage.ManageIdentifier;
import invite.provision.Provisioning;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Transient;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.util.StringUtils;

import java.io.Serializable;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static invite.security.InstitutionAdmin.*;

@Entity(name = "users")
@NoArgsConstructor
@Getter
@Setter
@SuppressWarnings("unchecked")
public class User implements Serializable, Provisionable {

    public static final String SURF_CRM_ID = "surf-crm-id";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column
    @NotNull
    private String sub;

    @Column(name = "super_user")
    @NotNull
    private boolean superUser;

    @Column(name = "eduperson_principal_name")
    private String eduPersonPrincipalName;

    @Column(name = "given_name")
    private String givenName;

    @Column(name = "family_name")
    private String familyName;

    @Column(name = "middle_name")
    private String middleName;

    @Column(name = "name")
    private String name;

    @Column(name = "subject_id")
    private String subjectId;

    @Column(name = "eduid")
    private String eduId;

    @Column(name = "uid")
    private String uid;

    @Column(name = "schac_home_organization")
    private String schacHomeOrganization;

    @Column(name = "organization_guid")
    private String organizationGUID;

    //The surf-crm-id claim of the user, used to find the organizations (identity providers) of the user in Manage
    @Column(name = "surf_crm_id")
    private String surfCrmId;

    @Column(name = "institution_admin")
    @NotNull
    private boolean institutionAdmin;

    @Column(name = "institution_admin_by_invite")
    @NotNull
    private boolean institutionAdminByInvite;

    @Column
    private String email;

    @Column(name = "internal_placeholder_identifier")
    private String internalPlaceholderIdentifier;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "last_activity")
    private Instant lastActivity;

    @Column(name = "crm_contact_id")
    private String crmContactId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organisation_id")
    @JsonIgnore
    private Organisation organisation;

    //Only populated by the user details endpoint, as the lazy organisation can't be serialized outside a session
    @Transient
    private Organisation crmOrganisation;

    @OneToMany(mappedBy = "user", orphanRemoval = true, fetch = FetchType.EAGER, cascade = CascadeType.ALL)
    private Set<UserRole> userRoles = new HashSet<>();

    @OneToMany(mappedBy = "user", orphanRemoval = true, fetch = FetchType.EAGER, cascade = CascadeType.ALL)
    private Set<UserApplication> userApplications = new HashSet<>();

    //The application connected to the IdP of the User, if institution admin
    @Transient
    private List<Map<String, Object>> applications = Collections.emptyList();

    @Transient
    private Map<String, Object> institution = Collections.emptyMap();

    public User(Map<String, Object> attributes) {
        this(false, attributes);
    }

    public User(boolean superUser, Map<String, Object> attributes) {
        this.superUser = superUser;
        this.sub = (String) attributes.get("sub");
        this.eduPersonPrincipalName = (String) attributes.get("eduperson_principal_name");
        this.schacHomeOrganization = (String) attributes.get("schac_home_organization");
        this.email = (String) attributes.get("email");
        this.givenName = (String) attributes.get("given_name");
        this.familyName = (String) attributes.get("family_name");
        this.subjectId = (String) attributes.get("subject_id");
        this.eduId = (String) attributes.get("eduid");
        this.uid = ((List<String>) attributes.getOrDefault("uids", List.of())).stream().findAny().orElse(null);
        this.institutionAdmin = (boolean) attributes.getOrDefault(INSTITUTION_ADMIN, false);
        this.organizationGUID = (String) attributes.get(ORGANIZATION_GUID);
        if (!StringUtils.hasText(this.organizationGUID)) {
            this.organizationGUID = (String) attributes.get("surf-crm-id");
        }
        this.surfCrmId = (String) attributes.get(SURF_CRM_ID);
        this.applications = (List<Map<String, Object>>) attributes.getOrDefault(APPLICATIONS, Collections.emptyList());
        this.institution = (Map<String, Object>) attributes.getOrDefault(INSTITUTION, Collections.emptyMap());
        this.createdAt = Instant.now();
        this.lastActivity = this.createdAt;

        //Defensive mode, EPPN is not a required attribute for invite SP
        if (!StringUtils.hasText(this.eduPersonPrincipalName)) {
            this.eduPersonPrincipalName = this.email;
        }

        this.nameInvariant(attributes);
    }

    public User(UserRoleProvisioning userRoleProvisioning) {
        userRoleProvisioning.validate();
        this.sub = userRoleProvisioning.resolveSub();
        this.email = userRoleProvisioning.email;
        this.eduPersonPrincipalName = StringUtils.hasText(userRoleProvisioning.eduPersonPrincipalName) ? userRoleProvisioning.eduPersonPrincipalName : this.email;
        this.schacHomeOrganization = StringUtils.hasText(userRoleProvisioning.schacHomeOrganization) ? userRoleProvisioning.schacHomeOrganization : this.schacHomeOrganization;
        this.name = userRoleProvisioning.name;
        this.givenName = userRoleProvisioning.givenName;
        this.familyName = userRoleProvisioning.familyName;
        this.createdAt = Instant.now();
        this.lastActivity = this.createdAt;
        this.nameInvariant(Map.of(
                "name", StringUtils.hasText(this.name) ? this.name : "",
                "preferred_username", ""
        ));
    }

    public User(boolean superUser, String eppn, String sub, String schacHomeOrganization, String givenName, String familyName, String email) {
        this.superUser = superUser;
        this.eduPersonPrincipalName = eppn;
        this.sub = sub;
        this.schacHomeOrganization = schacHomeOrganization;
        this.givenName = givenName;
        this.familyName = familyName;
        this.name = String.format("%s %s", givenName, familyName);
        this.email = email;
        this.createdAt = Instant.now();
        this.lastActivity = Instant.now();
    }

    private void nameInvariant(Map<String, Object> attributes) {
        String name = (String) attributes.get("name");
        String preferredUsername = (String) attributes.get("preferred_username");
        if (StringUtils.hasText(name)) {
            this.name = name;
        } else if (StringUtils.hasText(preferredUsername)) {
            this.name = preferredUsername;
        } else if (StringUtils.hasText(this.givenName) && StringUtils.hasText(this.familyName)) {
            this.name = this.givenName + " " + this.familyName;
        } else if (StringUtils.hasText(this.email) && this.email.contains("@")) {
            this.name = Stream.of(this.email.substring(0, this.email.indexOf("@")).toLowerCase().split("\\."))
                    .map(StringUtils::capitalize)
                    .collect(Collectors.joining(" "));
        } else if (StringUtils.hasText(this.sub)) {
            this.name = StringUtils.capitalize(this.sub.substring(this.sub.lastIndexOf(":") + 1));
        }
        nameInvariant();
    }

    public void nameInvariant() {
        if (!StringUtils.hasText(this.givenName) &&
                !StringUtils.hasText(this.familyName) &&
                StringUtils.hasText(this.name) &&
                this.name.contains(" ")) {
            List<String> names = Arrays.asList(this.name.split(" "));
            this.givenName = names.get(0);
            this.familyName = String.join(" ", names.stream().skip(1).toList());
        }
    }

    @JsonIgnore
    public UserRole addUserRole(UserRole userRole) {
        this.userRoles.add(userRole);
        userRole.setUser(this);
        return userRole;
    }

    @JsonIgnore
    public UserApplication addUserApplication(UserApplication userApplication) {
        this.userApplications.add(userApplication);
        userApplication.setUser(this);
        return userApplication;
    }

    @JsonIgnore
    public Set<ManageIdentifier> manageIdentifierSet() {
        return manageIdentifierSet(this.userRoles);
    }

    @JsonIgnore
    public Set<ManageIdentifier> manageIdentifierSet(UserRole userRole) {
        return manageIdentifierSet(Set.of(userRole));
    }

    private Set<ManageIdentifier> manageIdentifierSet(Set<UserRole> userRoleSet) {
        return userRoleSet.stream()
                //Deprovisioned userRoles do not count, as the user is already removed from the provisionings
                .filter(userRole -> !userRole.isDeprovisioned())
                .filter(userRole -> userRole.getAuthority().equals(Authority.GUEST) || userRole.isGuestRoleIncluded())
                .map(userRole -> userRole.getRole().getApplicationUsages())
                .flatMap(Collection::stream)
                .map(applicationUsage -> new ManageIdentifier(applicationUsage.getApplication().getManageId(), applicationUsage.getApplication().getManageType()))
                .collect(Collectors.toSet());
    }

    @JsonIgnore
    public Map<String, Object> asMap() {
        if (!StringUtils.hasText(sub)) {
            throw new IllegalArgumentException("Sub is empty for User: " + this.getId());
        }
        //Avoid null-pointers (at any cost). The minimal requirement is sub, as this is a non-null database column
        String notNullIdentifier = StringUtils.hasText(email) ? email : StringUtils.hasText(eduPersonPrincipalName) ? eduPersonPrincipalName : sub;
        Instant epochStart = Instant.ofEpochMilli(0);
        return Map.of(
                //Defensive because of non-persisted users - only in tests
                "id", Objects.isNull(id) ? 0L : id,
                "name", StringUtils.hasText(name) ? name : notNullIdentifier,
                "email", notNullIdentifier,
                "createdAt", createdAt != null ? createdAt : epochStart,
                "lastActivity", lastActivity != null ? lastActivity : epochStart,
                "schacHomeOrganization", StringUtils.hasText(schacHomeOrganization) ? schacHomeOrganization : "Unknown schac",
                "sub", sub
        );
    }

    @JsonIgnore
    public boolean updateAttributes(Map<String, Object> attributes) {
        boolean changed = false;
        String newEdupersonPrincipalName = (String) attributes.get("eduperson_principal_name");
        changed = changed || !Objects.equals(this.eduPersonPrincipalName, newEdupersonPrincipalName);
        this.eduPersonPrincipalName = newEdupersonPrincipalName;

        String newSchacHomeOrganization = (String) attributes.get("schac_home_organization");
        changed = changed || !Objects.equals(this.schacHomeOrganization, newSchacHomeOrganization);
        this.schacHomeOrganization = newSchacHomeOrganization;

        String newGivenName = (String) attributes.get("given_name");
        changed = changed || !Objects.equals(this.givenName, newGivenName);
        this.givenName = newGivenName;

        String newFamilyName = (String) attributes.get("family_name");
        changed = changed || !Objects.equals(this.familyName, newFamilyName);
        this.familyName = newFamilyName;

        String newEmail = (String) attributes.get("email");
        changed = changed || !Objects.equals(this.email, newEmail);
        this.email = newEmail;

        String newSubjectId = (String) attributes.get("subject_id");
        changed = changed || !Objects.equals(this.subjectId, newSubjectId);
        this.subjectId = newSubjectId;

        String newOrganizationGUID = (String) attributes.get("surf-crm-id");
        changed = changed || !Objects.equals(this.organizationGUID, newOrganizationGUID);
        this.organizationGUID = newOrganizationGUID;

        this.lastActivity = Instant.now();

        String currentName = this.name;
        String currentGivenName = this.givenName;
        String currentFamilyName = this.familyName;

        this.nameInvariant(attributes);

        changed = changed || !Objects.equals(this.name, currentName) || !Objects.equals(this.givenName, currentGivenName)
                || !Objects.equals(this.familyName, currentFamilyName);

        this.updateRemoteAttributes(attributes);
        return changed;
    }

    @JsonIgnore
    public boolean updateSurfCrmId(Map<String, Object> attributes) {
        String newSurfCrmId = (String) attributes.get(SURF_CRM_ID);
        if (StringUtils.hasText(newSurfCrmId) && !newSurfCrmId.equals(this.surfCrmId)) {
            this.surfCrmId = newSurfCrmId;
            return true;
        }
        return false;
    }

    @JsonIgnore
    public void updateRemoteAttributes(Map<String, Object> attributes) {
        this.institutionAdmin = (boolean) attributes.getOrDefault(INSTITUTION_ADMIN, false);
        this.organizationGUID = (String) attributes.get(ORGANIZATION_GUID);
        if (!StringUtils.hasText(this.organizationGUID)) {
            this.organizationGUID = (String) attributes.get("surf-crm-id");
        }
        this.applications = (List<Map<String, Object>>) attributes.getOrDefault(APPLICATIONS, Collections.emptyList());
        this.institution = (Map<String, Object>) attributes.getOrDefault(INSTITUTION, Collections.emptyMap());
    }

    @JsonIgnore
    public Optional<UserRole> latestUserRole() {
        return this.userRoles.stream().max(Comparator.comparing(UserRole::getCreatedAt));
    }

    @JsonIgnore
    public Optional<UserRole> userRoleForRole(Role role) {
        return this.userRoles.stream().filter(userRole -> userRole.getRole().getId().equals(role.getId())).findFirst();
    }

    @JsonIgnore
    public List<UserRole> userRolesForProvisioning(Provisioning provisioning) {
        List<ManageIdentifier> remoteApplications = provisioning.getRemoteApplications();
        return userRoles.stream()
                .filter(userRole -> userRole.getRole().getApplicationUsages()
                        .stream().anyMatch(applicationUsage -> remoteApplications.contains(
                                new ManageIdentifier(applicationUsage.getApplication().getManageId(),
                                        applicationUsage.getApplication().getManageType())
                        )))
                .toList();
    }

    public String getName() {
        if (StringUtils.hasText(givenName) && StringUtils.hasText(familyName)) {
            return String.format("%s %s%s", givenName, StringUtils.hasText(middleName) ? middleName + " " : "", familyName);
        }
        return name;
    }

}
