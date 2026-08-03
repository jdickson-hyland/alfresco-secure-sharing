package org.alfresco.securesharing.webscript;

import org.alfresco.service.cmr.repository.NodeRef;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.alfresco.securesharing.model.ShareLink;
import org.alfresco.securesharing.model.ShareLinkRequest;
import org.alfresco.securesharing.service.SecureShareService;
import org.alfresco.securesharing.service.SecureSharingException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.extensions.webscripts.Cache;
import org.springframework.extensions.webscripts.DeclarativeWebScript;
import org.springframework.extensions.webscripts.Status;
import org.springframework.extensions.webscripts.WebScriptException;
import org.springframework.extensions.webscripts.WebScriptRequest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * POST /alfresco/service/api/secure-sharing/share-links
 * <p>
 * Creates a secure share link for an Alfresco node. Requires user authentication.
 */
public class CreateShareLinkWebScript extends DeclarativeWebScript {

    private static final Log logger = LogFactory.getLog(CreateShareLinkWebScript.class);

    private SecureShareService secureShareService;

    public void setSecureShareService(SecureShareService secureShareService) {
        this.secureShareService = secureShareService;
    }

    @Override
    public Map<String, Object> executeImpl(WebScriptRequest req, Status status, Cache cache) {
        logger.debug("POST /api/secure-sharing/share-links received");
        ShareLinkRequest request = parseRequest(req, status);
        if (request == null) {
            logger.debug("Request parsing failed: code=" + status.getCode() + ", message=" + status.getMessage());
            return buildErrorModel(status);
        }

        logger.debug("Parsed request: nodeRef=" + request.getNodeRef()
                + ", accessType=" + request.getAccessType()
                + ", expiryDays=" + request.getExpiryDays()
                + ", expiryHours=" + request.getExpiryHours()
                + ", oneTimeUse=" + request.isOneTimeUse()
                + ", allowedEmails=" + request.getAllowedEmails());

        NodeRef nodeRef;
        try {
            nodeRef = new NodeRef(request.getNodeRef());
        } catch (Exception e) {
            status.setCode(Status.STATUS_BAD_REQUEST);
            status.setMessage("Invalid nodeRef format: " + request.getNodeRef());
            logger.debug("Invalid nodeRef format: " + request.getNodeRef());
            return buildErrorModel(status);
        }

        try {
            ShareLink link = secureShareService.createShareLink(nodeRef, request);
            status.setCode(Status.STATUS_CREATED);
            logger.debug("Create share link response [201]: token=" + link.getToken()
                    + ", shareUrl=" + link.getShareUrl()
                    + ", expiryDate=" + link.getExpiryDate()
                    + ", documentName=" + link.getDocumentName());
            return buildSuccessModel(link);
        } catch (SecureSharingException e) {
            return handleServiceException(e, status);
        }
    }

    private ShareLinkRequest parseRequest(WebScriptRequest req, Status status) {
        String body;
        try (InputStream in = req.getContent().getInputStream()) {
            body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            status.setCode(Status.STATUS_BAD_REQUEST);
            status.setMessage("Unable to read request body");
            return null;
        }

        JSONObject json;
        try {
            json = new JSONObject(body);
        } catch (JSONException e) {
            status.setCode(Status.STATUS_BAD_REQUEST);
            status.setMessage("Invalid JSON: " + e.getMessage());
            return null;
        }

        if (!json.has("nodeRef") || json.getString("nodeRef").isEmpty()) {
            status.setCode(Status.STATUS_BAD_REQUEST);
            status.setMessage("'nodeRef' is required");
            return null;
        }

        ShareLinkRequest request = new ShareLinkRequest();
        request.setNodeRef(json.getString("nodeRef"));
        request.setExpiryDays(json.optInt("expiryDays", 0));
        request.setExpiryHours(json.optInt("expiryHours", 0));
        request.setOneTimeUse(json.optBoolean("oneTimeUse", false));

        String accessTypeStr = json.optString("accessType", "PUBLIC").toUpperCase();
        try {
            request.setAccessType(ShareLinkRequest.AccessType.valueOf(accessTypeStr));
        } catch (IllegalArgumentException e) {
            status.setCode(Status.STATUS_BAD_REQUEST);
            status.setMessage("Invalid accessType. Use 'PUBLIC' or 'SECURE'");
            return null;
        }

        if (json.has("allowedEmails")) {
            JSONArray emailArray = json.getJSONArray("allowedEmails");
            List<String> emails = new ArrayList<>();
            for (int i = 0; i < emailArray.length(); i++) {
                emails.add(emailArray.getString(i).toLowerCase().trim());
            }
            request.setAllowedEmails(emails);
        }

        return request;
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
            case INVALID_REQUEST:
                status.setCode(Status.STATUS_BAD_REQUEST);
                break;
            case ACCESS_DENIED:
                status.setCode(Status.STATUS_FORBIDDEN);
                break;
            case NOT_FOUND:
                status.setCode(Status.STATUS_NOT_FOUND);
                break;
            default:
                status.setCode(Status.STATUS_INTERNAL_SERVER_ERROR);
        }
        status.setMessage(e.getMessage());
        logger.warn("Share link creation failed: " + e.getMessage());
        return buildErrorModel(status);
    }
}
