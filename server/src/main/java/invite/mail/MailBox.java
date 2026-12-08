package invite.mail;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.mustachejava.DefaultMustacheFactory;
import com.github.mustachejava.MustacheFactory;
import invite.cron.IdPMetaDataResolver;
import invite.cron.IdentityProvider;
import invite.manage.Manage;
import invite.model.Authority;
import invite.model.GroupedProviders;
import invite.model.Invitation;
import invite.model.InvitationRole;
import invite.model.Language;
import invite.model.Provisionable;
import invite.model.User;
import invite.model.UserRole;
import invite.utils.InstantAnalyzer;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.SneakyThrows;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.io.StringWriter;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@SuppressWarnings("unchecked")
public class MailBox {

    private static final Log LOG = LogFactory.getLog(MailBox.class);

    private final JavaMailSender mailSender;
    private final String clientUrl;
    private final String welcomeUrl;
    private final String emailFrom;
    private final String contactEmail;
    private final String supportEmail;
    private final String environment;
    private final String productName;

    private final Map<String, Map<String, String>> subjects;

    private static final String PRIVACY_URL_NL = "https://support.surfconext.nl/privacy-nl";
    private static final String PRIVACY_URL_EN = "https://support.surfconext.nl/privacy";
    private static final String LOGO_CONTENT_ID = "surfLogo";
    // Optional overlay (symlink to app-customizations/server), any file here wins over the default template
    private static final String CUSTOMIZATIONS_TEMPLATES = "myCustomizations/templates/";

    private final MustacheFactory htmlMustacheFactory = new DefaultMustacheFactory(MailBox::templateReader);

    //Plain-text mails must not be HTML-escaped: "Brown & Sons" would otherwise arrive as "Brown &amp; Sons"
    private final MustacheFactory textMustacheFactory = new DefaultMustacheFactory(MailBox::templateReader) {
        @Override
        public void encode(String value, Writer writer) {
            try {
                writer.write(value);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    };

    private static Reader templateReader(String resourceName) {
        ClassLoader classLoader = MailBox.class.getClassLoader();
        InputStream stream = classLoader.getResourceAsStream(CUSTOMIZATIONS_TEMPLATES + resourceName);
        if (stream == null) {
            stream = classLoader.getResourceAsStream("templates/" + resourceName);
        }
        return stream != null ? new InputStreamReader(stream, StandardCharsets.UTF_8) : null;
    }

    private final IdPMetaDataResolver idPMetaDataResolver;
    private final Manage manage;

    public MailBox(ObjectMapper objectMapper,
                   IdPMetaDataResolver idPMetaDataResolver,
                   JavaMailSender mailSender,
                   String emailFrom,
                   String contactEmail,
                   String supportEmail,
                   String clientUrl,
                   String welcomeUrl,
                   String environment,
                   String productName,
                   Manage manage) throws IOException {
        this.mailSender = mailSender;
        this.idPMetaDataResolver = idPMetaDataResolver;
        this.manage = manage;
        this.emailFrom = emailFrom;
        this.contactEmail = contactEmail;
        this.supportEmail = supportEmail;
        this.clientUrl = clientUrl;
        this.welcomeUrl = welcomeUrl;
        this.environment = environment;
        this.productName = productName;
        ClassPathResource subjectsOverride = new ClassPathResource(CUSTOMIZATIONS_TEMPLATES + "subjects.json");
        ClassPathResource subjectsResource = subjectsOverride.exists() ? subjectsOverride : new ClassPathResource("/templates/subjects.json");
        try (InputStream subjectsStream = subjectsResource.getInputStream()) {
            this.subjects = objectMapper.readValue(subjectsStream, new TypeReference<>() {
            });
        }

    }

    @SneakyThrows
    public void sendInviteMail(Provisionable provisionable,
                               Invitation invitation,
                               List<GroupedProviders> groupedProviders,
                               Language language,
                               Optional<String> optionalIdpName) {
        Authority intendedAuthority = invitation.getIntendedAuthority();
        String title = String.format(subjects.get(language.name()).get("newInvitation"),
                invitation.getRoles().stream().map(role -> role.getRole().getName()).collect(Collectors.joining(", ")));
        Map<String, Object> variables = new HashMap<>();
        variables.put("groupedProviders", groupedProviders);
        variables.put("title", title);
        variables.put("language", language.name());
        if (provisionable instanceof User user) {
            Optional<IdentityProvider> identityProvider = idPMetaDataResolver
                    .getIdentityProvider(user.getSchacHomeOrganization());
            variables.put("institutionName", identityProvider
                    .map(idp -> idp.getName())
                    .orElse(user.getSchacHomeOrganization()));
            //Only absolute http(s) logos can be rendered by mail clients, base64 or relative ones are skipped
            identityProvider
                    .map(idp -> idp.getLogoUrl())
                    .filter(logo -> logo != null && logo.matches("(?i)^https?://[^\\s\"'<>]+$"))
                    .ifPresent(logo -> variables.put("senderLogoUrl", logo));
        } else {
            variables.put("institutionName", "SURF");
        }
        optionalIdpName.ifPresent(idpName -> variables.put("idpName", idpName));
        variables.put("roles", splitListSemantically(invitation.getRoles().stream()
                .map(invitationRole -> invitationRole.getRole().getName()).toList()));
        if (invitation.getRoles().stream()
                .anyMatch(invitationRole -> StringUtils.hasText(invitationRole.getRole().getInviterDisplayName()))) {
            variables.put("displaySenderName", splitListSemantically(invitation.getRoles().stream()
                    .map(invitationRole -> invitationRole.getRole().getInviterDisplayName())
                    .filter(Objects::nonNull)
                    .toList()));
        } else {
            variables.put("displaySenderName", provisionable.getName());
        }
        if (StringUtils.hasText(invitation.getMessage())) {
            //Free text supplied by another user: {{message}} is raw for the plain text, {{{messageHtml}}} is escaped
            variables.put("message", invitation.getMessage());
            variables.put("messageHtml", htmlMessage(invitation.getMessage()));
        }
        List<GroupedProviders> applicationProviders = invitation.getApplications().stream()
                .map(invitationApplication -> invitationApplication.getApplication())
                .map(application -> manage.providerById(application.getManageType(), application.getManageId()))
                .filter(provider -> !CollectionUtils.isEmpty(provider))
                .map(provider -> new GroupedProviders(provider, List.of(), null))
                .toList();
        variables.put("applicationProviders", applicationProviders);
        variables.put("applicationNames", applicationProviders.stream()
                .map(GroupedProviders::getName).filter(Objects::nonNull).collect(Collectors.joining(", ")));
        variables.put("roleCards", roleCards(invitation, groupedProviders, language));
        variables.put("singleRole", invitation.getRoles().size() == 1);
        variables.put("authorityGuest", intendedAuthority.equals(Authority.GUEST));
        variables.put("authorityInviter", intendedAuthority.equals(Authority.INVITER));
        variables.put("authorityManager", intendedAuthority.equals(Authority.MANAGER));
        variables.put("invitation", invitation);
        variables.put("intendedAuthority", invitation.getIntendedAuthority().translate(language.name()));
        variables.put("user", provisionable);
        if (!environment.equalsIgnoreCase("prod")) {
            variables.put("environment", environment);
        }
        String url = intendedAuthority.equals(Authority.GUEST) ? welcomeUrl : clientUrl;

        variables.put("url", String.format("%s/invitation/accept?hash=%s", url, invitation.getHash()));
        variables.put("useEduID", invitation.isEduIDOnly());
        variables.put("senderName", variables.get("displaySenderName"));
        variables.put("senderOrganization", variables.get("institutionName"));

        String cause;
        if (provisionable instanceof User user) {
            cause = user.getSub();
        } else {
            cause = provisionable.getName();
        }
        sendMail(String.format("invitation_%s", language.name()),
                title,
                cause,
                variables,
                Map.of(),
                invitation.getEmail());
    }

    //One card per role in the invitation mail: its name, how long it is valid and the applications it gives access to
    private List<Map<String, Object>> roleCards(Invitation invitation, List<GroupedProviders> groupedProviders, Language language) {
        return invitation.getRoles().stream()
                .map(InvitationRole::getRole)
                .map(role -> {
                    Map<String, Object> card = new HashMap<>();
                    card.put("name", role.getName());
                    card.put("validity", InstantAnalyzer.analyze(Stream.of(role.deriveExpirationDate()), language.name()));
                    card.put("applications", groupedProviders.stream()
                            .filter(groupedProvider -> groupedProvider.roles().stream()
                                    .anyMatch(r -> Objects.equals(r.getName(), role.getName())))
                            .map(GroupedProviders::getName)
                            .filter(Objects::nonNull)
                            .collect(Collectors.joining(", ")));
                    return card;
                })
                .toList();
    }

    private void addInlineImages(MimeMessageHelper helper, Map<String, String> imagePathsMap) {
        imagePathsMap.forEach((cid, resourcePath) -> {
            addInlineImage(helper, cid, resourcePath);
        });
    }

    @SneakyThrows
    private void addInlineImage(MimeMessageHelper helper, String cid, String resourcePath) {
        ClassPathResource resource = new ClassPathResource(resourcePath);
        if (resource.exists()) {
            helper.addInline(cid, resource);
        }
    }

    @SneakyThrows
    public String inviteMailURL(Invitation invitation) {
        Authority intendedAuthority = invitation.getIntendedAuthority();
        String url = intendedAuthority.equals(Authority.GUEST) ? welcomeUrl : clientUrl;

        return String.format("%s/invitation/accept?hash=%s", url, invitation.getHash());
    }

    @SneakyThrows
    public String sendUserRoleExpirationNotificationMail(UserRole userRole,
                                                         GroupedProviders groupedProvider,
                                                         int nbrOfDays) {
        String lang = preferredLanguage().toLowerCase();
        String title = String.format(subjects.get(lang).get("roleExpirationNotification"),
                userRole.getAuthority().translate(lang),
                userRole.getRole().getName());
        Map<String, Object> variables = new HashMap<>();
        variables.put("title", title);
        variables.put("userRole", userRole);
        if (groupedProvider != null) {
            variables.put("groupedProvider", groupedProvider);
        }
        variables.put("nbrOfDays", nbrOfDays);
        variables.put("contactEmail", contactEmail);
        variables.put("authority", userRole.getAuthority().translate(lang));
        if (!environment.equalsIgnoreCase("prod")) {
            variables.put("environment", environment);
        }
        return sendMail(String.format("role_expiration_%s", lang),
                title,
                "RoleExpirationNotifier",
                variables,
                Collections.emptyMap(),
                userRole.getUser().getEmail());
    }

    @SneakyThrows
    public String sendInvitationAcceptedMail(Invitation invitation, User inviter, User invitee) {
        String lang = preferredLanguage().toLowerCase();
        if (!subjects.containsKey(lang)) {
            lang = "en";
        }
        String title = String.format(subjects.get(lang).get("invitationAccepted"), invitee.getName());
        Map<String, Object> variables = new HashMap<>();
        variables.put("title", title);
        variables.put("name", invitee.getName());
        variables.put("inviter", inviter);
        variables.put("roles", splitListSemantically(invitation.getRoles().stream()
                .map(invitationRole -> invitationRole.getRole().getName()).toList()));
        if (!environment.equalsIgnoreCase("prod")) {
            variables.put("environment", environment);
        }
        return sendMail(String.format("invitation_accepted_%s", lang),
                title,
                invitee.getName(),
                variables,
                Map.of(),
                inviter.getEmail());
    }

    @SneakyThrows
    public void sendFeedbackMail(User user, String message, String url, byte[] screenshotBytes,
                                 String screenshotName, String screenshotContentType) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("user", user);
        variables.put("title", "Invite feedback form");
        variables.put("date", LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy")));
        variables.put("message", message);
        variables.put("messageHtml", htmlMessage(message));
        //The url is client supplied and ends up in an href: only absolute http(s) links
        if (url != null && url.matches("(?i)^https?://[^\\s\"'<>]+$")) {
            variables.put("url", url);
        }
        if (!environment.equalsIgnoreCase("prod")) {
            variables.put("environment", environment);
        }
        variables.put("env", environment);
        MailAttachment attachment = null;
        if (screenshotBytes != null && screenshotBytes.length > 0) {
            attachment = new MailAttachment(
                    screenshotName == null ? "feedback.png" : screenshotName,
                    screenshotBytes,
                    screenshotContentType == null ? "image/png" : screenshotContentType);
        }
        sendMail("feedback_en", "Feedback", user.getEmail(), variables, Map.of(), attachment, supportEmail);
    }

    private String preferredLanguage() {
        return LocaleContextHolder.getLocale().getLanguage();
    }

    private String sendMail(String templateName,
                            String subject,
                            String cause,
                            Map<String, Object> variables,
                            Map<String, String> images,
                            String... to) throws MessagingException, IOException {
        return sendMail(templateName, subject, cause, variables, images, null, to);
    }

    private String sendMail(String templateName,
                            String subject,
                            String cause,
                            Map<String, Object> variables,
                            Map<String, String> images,
                            MailAttachment attachment,
                            String... to) throws MessagingException, IOException {
        variables.putIfAbsent("productName", this.productName);
        boolean dutch = templateName.endsWith("_" + Language.nl.name());
        variables.putIfAbsent("lang", dutch ? Language.nl.name() : Language.en.name());
        variables.putIfAbsent("nl", dutch);
        variables.putIfAbsent("supportEmail", this.supportEmail);
        variables.putIfAbsent("privacyUrl", dutch ? PRIVACY_URL_NL : PRIVACY_URL_EN);
        String htmlText = this.mailTemplate(htmlMustacheFactory, templateName + ".html", variables);
        String plainText = this.mailTemplate(textMustacheFactory, templateName + ".txt", variables);

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true);
        helper.setSubject(subject);
        setText(plainText, htmlText, helper);
        //Inline (cid:) image: Gmail and Outlook strip inline SVG and data: URIs. Must be added after setText
        helper.addInline(LOGO_CONTENT_ID, new ClassPathResource("templates/surf_logo.png"), "image/png");
        helper.setTo(to);
        helper.setFrom(emailFrom);

        addInlineImages(helper, images);
        if (attachment != null) {
            helper.addAttachment(attachment.filename(), new ByteArrayResource(attachment.bytes()), attachment.contentType());
        }
        message.saveChanges();

        LOG.info(String.format("Sending email %s to %s by user %s with ID %s",
                subject,
                String.join(", ", to),
                cause,
                message.getMessageID()));

        doSendMail(message);
        return htmlText;
    }

    protected void setText(String plainText, String htmlText, MimeMessageHelper helper) throws MessagingException, IOException {
        helper.setText(plainText, htmlText);
    }

    protected void doSendMail(MimeMessage message) {
        new Thread(() -> mailSender.send(message)).start();
    }

    private String mailTemplate(MustacheFactory mustacheFactory, String templateName, Map<String, Object> context) {
        return mustacheFactory.compile(templateName).execute(new StringWriter(), context).toString();
    }

    /**
     * Free text from another user: HTML-escaped, with line breaks as {@code <br/>} because
     * CSS white-space is ignored by e.g. Outlook. Use only with {{{messageHtml}}}.
     */
    private static String htmlMessage(String message) {
        return HtmlUtils.htmlEscape(message).replaceAll("\r?\n", "<br/>");
    }

    private String splitListSemantically(List<String> values) {
        if (CollectionUtils.isEmpty(values)) {
            return "";
        }
        if (values.size() == 1) {
            return values.get(0);
        }
        String separator = preferredLanguage().toLowerCase().equals("en") ? " and " : " en ";
        return values.subList(0, values.size() - 1).stream()
                .collect(Collectors.joining(", ")) + separator +
                values.get(values.size() - 1);

    }


    private record MailAttachment(String filename, byte[] bytes, String contentType) {
    }

}
