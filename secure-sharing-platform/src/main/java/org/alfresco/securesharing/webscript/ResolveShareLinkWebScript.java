package org.alfresco.securesharing.webscript;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.alfresco.securesharing.model.ShareLink;
import org.alfresco.securesharing.service.SecureShareService;
import org.alfresco.securesharing.service.SecureSharingException;
import org.springframework.extensions.webscripts.Cache;
import org.springframework.extensions.webscripts.DeclarativeWebScript;
import org.springframework.extensions.webscripts.Status;
import org.springframework.extensions.webscripts.WebScriptRequest;

import java.util.HashMap;
import java.util.Map;

/**
 * GET /alfresco/service/api/secure-sharing/share-links/{token}
 * <p>
 * Resolves a share link, validates access credentials, and returns document metadata.
 * Requires no Alfresco authentication — access control is handled by the service layer.
 */
public class ResolveShareLinkWebScript extends DeclarativeWebScript {

    private static final Log logger = LogFactory.getLog(ResolveShareLinkWebScript.class);

    private SecureShareService secureShareService;

    public void setSecureShareService(SecureShareService secureShareService) {
        this.secureShareService = secureShareService;
    }

    @Override
    public Map<String, Object> executeImpl(WebScriptRequest req, Status status, Cache cache) {
        String token = req.getServiceMatch().getTemplateVars().get("token");
        if (token == null || token.isEmpty()) {
            status.setCode(Status.STATUS_BAD_REQUEST);
            status.setMessage("Token is required");
            logger.debug("Resolve share link rejected: missing token");
            return buildErrorModel(status);
        }

        String email    = req.getParameter("email");
        String password = req.getParameter("password");

        logger.debug("GET /api/secure-sharing/share-links/{token}: token=" + token
                + ", email=" + email + ", passwordProvided=" + (password != null && !password.isEmpty()));

        try {
            ShareLink link = secureShareService.resolveShareLink(token, email, password);
            cache.setNeverCache(true);
            logger.debug("Resolve share link response [200]: token=" + token
                    + ", node=" + link.getNodeRef() + ", documentName=" + link.getDocumentName());
            return buildSuccessModel(link);
        } catch (SecureSharingException e) {
            return handleServiceException(e, status);
        }
    }

    private Map<String, Object> buildSuccessModel(ShareLink link) {
        Map<String, Object> model = new HashMap<>();
        model.put("link", link);
        return model;
    }

    private Map<String, Object> buildErrorModel(Status status) {
        Map<String, Object> model = new HashMap<>();
        model.put("errorCode", status.getCode());
        model.put("errorMessage", status.getMessage());
        return model;
    }

    private Map<String, Object> handleServiceException(SecureSharingException e, Status status) {
        switch (e.getErrorCode()) {
            case NOT_FOUND:
                status.setCode(Status.STATUS_NOT_FOUND);
                break;
            case EXPIRED:
            case ALREADY_USED:
                status.setCode(Status.STATUS_GONE);
                break;
            case ACCESS_DENIED:
                status.setCode(Status.STATUS_FORBIDDEN);
                break;
            default:
                status.setCode(Status.STATUS_INTERNAL_SERVER_ERROR);
        }
        status.setMessage(e.getMessage());
        logger.debug("Share link resolution failed [" + e.getErrorCode() + "]: " + e.getMessage());
        return buildErrorModel(status);
    }
}
