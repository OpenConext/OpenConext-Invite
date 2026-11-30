package invite.config;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "config")
@Getter
@Setter
@NoArgsConstructor
public class Config {

    private String clientUrl;
    private String welcomeUrl;
    private String serverUrl;
    private String serverWelcomeUrl;
    private String eduidEntityId;
    private boolean roleSearchRequired;
    private boolean pastDateAllowed;
    private boolean performanceSeedAllowed;
    private String groupUrnPrefix;
    private boolean authenticated;
    private String name;
    private String eduidIdpSchacHomeOrganization;
    private List<String> missingAttributes;
    private String languages;
    private String environment;
    private List<RequestedAuthnContext> acrRequirements;
    //Organizations that use Invite without SURF Access hide the left-hand menu: no menu is shown and Access is never called
    private boolean accessMenuEnabled = true;
    //The base url of SURF Access, the target of the links in the left-hand menu
    private String accessUrl;
    //Shows the floating feedback widget that mails the feedback (and optional screenshot) to the support address
    private boolean feedbackWidgetEnabled;
    //Feature toggle for the dark / light mode switcher; on unless explicitly disabled
    private boolean themeSwitcherEnabled = true;
    //Feature to auto-sync PdP rules and applications
    private boolean autoPdpPolicy;

    public Config(Config base) {
        this.clientUrl = base.clientUrl;
        this.welcomeUrl = base.welcomeUrl;
        this.serverUrl = base.serverUrl;
        this.serverWelcomeUrl = base.serverWelcomeUrl;
        this.eduidEntityId = base.eduidEntityId;
        this.pastDateAllowed = base.pastDateAllowed;
        this.performanceSeedAllowed = base.performanceSeedAllowed;
        this.roleSearchRequired = base.roleSearchRequired;
        this.groupUrnPrefix = base.groupUrnPrefix;
        this.eduidIdpSchacHomeOrganization = base.eduidIdpSchacHomeOrganization;
        this.languages = base.languages;
        this.environment = base.environment;
        this.acrRequirements = base.acrRequirements;
        this.accessMenuEnabled = base.accessMenuEnabled;
        this.accessUrl = base.accessUrl;
        this.feedbackWidgetEnabled = base.feedbackWidgetEnabled;
        this.themeSwitcherEnabled = base.themeSwitcherEnabled;
        this.autoPdpPolicy = base.autoPdpPolicy;
    }

    public Config withAuthenticated(boolean authenticated) {
        this.setAuthenticated(authenticated);
        return this;
    }

    public Config withName(String name) {
        this.setName(name);
        return this;
    }

    public Config withMissingAttributes(List<String> missingAttributes) {
        this.setMissingAttributes(missingAttributes);
        return this;
    }

    public Config withGroupUrnPrefix(String groupUrnPrefix) {
        this.setGroupUrnPrefix(groupUrnPrefix);
        return this;
    }

    public Config withAutoPdpPolicy(boolean autoPdpPolicy) {
        this.setAutoPdpPolicy(autoPdpPolicy);
        return this;
    }

}
