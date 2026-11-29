package invite.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.io.Serializable;
import java.time.Instant;

/**
 * Lightweight representation of a Role, without any data from Manage, used for drop-downs
 */
@Getter
@AllArgsConstructor
public class RoleOption implements Serializable {

    private Long id;
    private String name;
    private String description;
    private String crmRoleId;
    private String organizationGUID;
    private Integer defaultExpiryDays;
    private Instant defaultExpiryDate;
    private boolean enforceEmailEquality;
    private boolean eduIDOnly;
    private String requestedAuthnContext;
    private boolean overrideSettingsAllowed;
    private boolean notifyInviter;

}
