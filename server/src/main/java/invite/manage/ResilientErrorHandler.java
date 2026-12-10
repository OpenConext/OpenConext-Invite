package invite.manage;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.Map;

public class ResilientErrorHandler implements RestClient.ResponseSpec.ErrorHandler {

    private static final Log LOG = LogFactory.getLog(ResilientErrorHandler.class);

    @Override
    public void handle(HttpRequest request, ClientHttpResponse response) throws IOException {
        //ignore
        LOG.warn(String.format("Error from Manage: %s, %s, %s, %s",
                request.getURI(),
                request.getMethod(),
                response.getStatusText(),
                new String(response.getBody().readAllBytes())));
    }

    protected static boolean ignoreError(Map<String, Object> errorMap) {
        return errorMap.containsKey("validations") && ((String) errorMap.get("validations")).contains("No data is changed");
    }

}
