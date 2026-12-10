package invite.eduid;

import invite.exception.RemoteException;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.support.BasicAuthenticationInterceptor;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;

@Service
public class EduID {

    private static final Log LOG = LogFactory.getLog(EduID.class);

    private final String uri;
    private final RestClient restClient;

    public EduID(@Value("${myconext.uri}") String uri,
                 @Value("${myconext.username}") String userName,
                 @Value("${myconext.password}") String password) {
        this.uri = uri;
        this.restClient = RestClient.builder()
                .requestInterceptor(new BasicAuthenticationInterceptor(userName, password))
                .defaultHeaders(headers -> {
                    headers.setContentType(MediaType.APPLICATION_JSON);
                    headers.setAccept(List.of(MediaType.APPLICATION_JSON));
                })
                .build();
    }

    public String provisionEduid(EduIDProvision eduIDProvision) {
        try {
            EduIDProvision response = restClient.post()
                    .uri(uri)
                    .body(eduIDProvision)
                    .retrieve()
                    .body(EduIDProvision.class);
            String eduIDValue = response.getEduIDValue();

            LOG.info(String.format("eduID %s for institution %s is eduID %s after eduID provisioning",
                    eduIDProvision.getEduIDValue(), eduIDProvision.getInstitutionGUID(), eduIDValue));

            return eduIDValue;
        } catch (RuntimeException e) {
            throw new RemoteException(HttpStatus.BAD_REQUEST, "Error in provisionEduid", e);
        }
    }
}
