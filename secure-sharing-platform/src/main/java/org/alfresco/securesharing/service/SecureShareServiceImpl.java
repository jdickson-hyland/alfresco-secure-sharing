package org.alfresco.securesharing.service;

import org.alfresco.model.ContentModel;
import org.alfresco.repo.action.executer.MailActionExecuter;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.service.cmr.action.Action;
import org.alfresco.service.cmr.action.ActionService;
import org.alfresco.service.cmr.attributes.AttributeService;
import org.alfresco.service.cmr.repository.ContentData;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.NodeService;
import org.alfresco.service.cmr.security.PermissionService;
import org.alfresco.service.namespace.QName;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.alfresco.securesharing.model.ShareLink;
import org.alfresco.securesharing.model.ShareLinkRequest;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Calendar;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

public class SecureShareServiceImpl implements SecureShareService {

    private static final Log logger = LogFactory.getLog(SecureShareServiceImpl.class);

    private static final String ATTR_SCOPE_1 = "securesharing";
    private static final String ATTR_SCOPE_2 = "links";
    private static final String PASSWORD_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    private NodeService nodeService;
    private AttributeService attributeService;
    private ActionService actionService;
    private PermissionService permissionService;
    /** Base URL injected via Spring, e.g. http://localhost:8080/alfresco */
    private String alfrescoBaseUrl = "http://localhost:8080/alfresco";

    // --- Spring setters ---

    public void setNodeService(NodeService nodeService) { this.nodeService = nodeService; }
    public void setAttributeService(AttributeService attributeService) { this.attributeService = attributeService; }
    public void setActionService(ActionService actionService) { this.actionService = actionService; }
    public void setPermissionService(PermissionService permissionService) { this.permissionService = permissionService; }
    public void setAlfrescoBaseUrl(String alfrescoBaseUrl) { this.alfrescoBaseUrl = alfrescoBaseUrl; }

    // --- SecureShareService ---

    @Override
    public ShareLink createShareLink(NodeRef nodeRef, ShareLinkRequest request) {
        validateRequest(nodeRef, request);

        String token = UUID.randomUUID().toString();
        String plainPassword = null;

        ShareLink link = new ShareLink();
        link.setToken(token);
        link.setNodeRef(nodeRef.toString());
        link.setExpiryDate(computeExpiry(request));
        link.setAccessType(request.getAccessType().name());
        link.setOneTimeUse(request.isOneTimeUse());
        link.setAccessed(false);
        link.setCreatedBy(AuthenticationUtil.getFullyAuthenticatedUser());
        link.setCreatedDate(new Date());

        if (request.getAccessType() == ShareLinkRequest.AccessType.SECURE) {
            if (request.getAllowedEmails() == null || request.getAllowedEmails().isEmpty()) {
                throw new SecureSharingException(SecureSharingException.ErrorCode.INVALID_REQUEST,
                        "Secure links require at least one allowed email address");
            }
            link.setAllowedEmails(request.getAllowedEmails());
            plainPassword = generatePassword();
            link.setPasswordHash(hash(token, plainPassword));
            logger.debug("Secure share link password generated: token=" + token + ", password=" + plainPassword
                    + ", allowedEmails=" + request.getAllowedEmails());
        }

        attributeService.setAttribute((Serializable) link.toMap(), ATTR_SCOPE_1, ATTR_SCOPE_2, token);
        logger.debug("Share link created: token=" + token + ", node=" + nodeRef
                + ", accessType=" + link.getAccessType() + ", expiryDate=" + link.getExpiryDate()
                + ", oneTimeUse=" + link.isOneTimeUse());

        String shareUrl = buildShareUrl(token);
        link.setShareUrl(shareUrl);
        link.setDocumentName(getNodeName(nodeRef));
        logger.debug("Share link URL: " + shareUrl + ", documentName=" + link.getDocumentName());

        if (request.getAccessType() == ShareLinkRequest.AccessType.SECURE) {
            String nodeName = link.getDocumentName();
            for (String email : request.getAllowedEmails()) {
                sendLinkEmail(email, nodeName, shareUrl);
                sendPasswordEmail(email, nodeName, plainPassword);
            }
        }

        return link;
    }

    @Override
    @SuppressWarnings("unchecked")
    public ShareLink resolveShareLink(String token, String email, String password) {
        logger.debug("Resolve share link request: token=" + token + ", email=" + email
                + ", passwordProvided=" + (password != null && !password.isEmpty()));
        Serializable raw = attributeService.getAttribute(ATTR_SCOPE_1, ATTR_SCOPE_2, token);
        if (raw == null) {
            throw new SecureSharingException(SecureSharingException.ErrorCode.NOT_FOUND,
                    "Share link not found: " + token);
        }

        ShareLink link = ShareLink.fromMap((Map<String, Serializable>) raw);

        if (link.getExpiryDate() != null && new Date().after(link.getExpiryDate())) {
            throw new SecureSharingException(SecureSharingException.ErrorCode.EXPIRED,
                    "Share link has expired");
        }

        if (link.isOneTimeUse() && link.isAccessed()) {
            throw new SecureSharingException(SecureSharingException.ErrorCode.ALREADY_USED,
                    "Share link has already been used");
        }

        if ("SECURE".equalsIgnoreCase(link.getAccessType())) {
            if (email == null || !link.getAllowedEmails().contains(email.toLowerCase().trim())) {
                throw new SecureSharingException(SecureSharingException.ErrorCode.ACCESS_DENIED,
                        "Email address is not authorised for this link");
            }
            if (password == null || !hash(token, password).equals(link.getPasswordHash())) {
                throw new SecureSharingException(SecureSharingException.ErrorCode.ACCESS_DENIED,
                        "Invalid password");
            }
        }

        if (link.isOneTimeUse()) {
            link.setAccessed(true);
            attributeService.setAttribute((Serializable) link.toMap(), ATTR_SCOPE_1, ATTR_SCOPE_2, token);
            logger.debug("One-time link marked as used: " + token);
        }

        NodeRef nodeRef = new NodeRef(link.getNodeRef());
        populateDocumentMetadata(link, nodeRef);

        logger.debug("Share link resolved: token=" + token + ", node=" + link.getNodeRef()
                + ", documentName=" + link.getDocumentName() + ", mimeType=" + link.getMimeType()
                + ", size=" + link.getSize());
        return link;
    }

    @Override
    public void revokeShareLink(String token) {
        if (attributeService.getAttribute(ATTR_SCOPE_1, ATTR_SCOPE_2, token) == null) {
            throw new SecureSharingException(SecureSharingException.ErrorCode.NOT_FOUND,
                    "Share link not found: " + token);
        }
        attributeService.removeAttribute(ATTR_SCOPE_1, ATTR_SCOPE_2, token);
        logger.debug("Share link revoked: " + token);
    }

    // --- Helpers ---

    private void validateRequest(NodeRef nodeRef, ShareLinkRequest request) {
        if (!nodeService.exists(nodeRef)) {
            throw new SecureSharingException(SecureSharingException.ErrorCode.INVALID_REQUEST,
                    "Node does not exist: " + nodeRef);
        }
        if (permissionService.hasPermission(nodeRef, PermissionService.READ)
                != org.alfresco.service.cmr.security.AccessStatus.ALLOWED) {
            throw new SecureSharingException(SecureSharingException.ErrorCode.ACCESS_DENIED,
                    "Insufficient permissions to share node: " + nodeRef);
        }
        if (request.getExpiryDays() == 0 && request.getExpiryHours() == 0) {
            throw new SecureSharingException(SecureSharingException.ErrorCode.INVALID_REQUEST,
                    "Expiry period must be at least 1 hour");
        }
    }

    private Date computeExpiry(ShareLinkRequest request) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, request.getExpiryDays());
        cal.add(Calendar.HOUR_OF_DAY, request.getExpiryHours());
        return cal.getTime();
    }

    private String generatePassword() {
        SecureRandom rng = new SecureRandom();
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(PASSWORD_CHARS.charAt(rng.nextInt(PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }

    public String hash(String token, String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((token + ":" + password).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : bytes) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private String buildShareUrl(String token) {
        return alfrescoBaseUrl + "/service/api/secure-sharing/share-links/" + token;
    }

    private String getNodeName(NodeRef nodeRef) {
        Serializable name = nodeService.getProperty(nodeRef, ContentModel.PROP_NAME);
        return name != null ? name.toString() : nodeRef.getId();
    }

    private void populateDocumentMetadata(ShareLink link, NodeRef nodeRef) {
        link.setDocumentName(getNodeName(nodeRef));
        QName contentPropQName = ContentModel.PROP_CONTENT;
        Serializable contentData = nodeService.getProperty(nodeRef, contentPropQName);
        if (contentData instanceof ContentData) {
            ContentData cd = (ContentData) contentData;
            link.setMimeType(cd.getMimetype());
            link.setSize(cd.getSize());
        }
    }

    private void sendLinkEmail(String to, String documentName, String shareUrl) {
        Action mailAction = actionService.createAction(MailActionExecuter.NAME);
        mailAction.setParameterValue(MailActionExecuter.PARAM_TO, to);
        mailAction.setParameterValue(MailActionExecuter.PARAM_SUBJECT,
                "Secure document shared with you: " + documentName);
        mailAction.setParameterValue(MailActionExecuter.PARAM_TEXT,
                "A document has been shared with you securely.\n\n"
                        + "Document: " + documentName + "\n"
                        + "Access link: " + shareUrl + "\n\n"
                        + "You will receive a separate email with your access password.\n"
                        + "This link may expire — please access it promptly.");
        try {
            actionService.executeAction(mailAction, null);
        } catch (Exception e) {
            logger.warn("Failed to send link email to " + to + ": " + e.getMessage());
        }
    }

    private void sendPasswordEmail(String to, String documentName, String password) {
        Action mailAction = actionService.createAction(MailActionExecuter.NAME);
        mailAction.setParameterValue(MailActionExecuter.PARAM_TO, to);
        mailAction.setParameterValue(MailActionExecuter.PARAM_SUBJECT,
                "Your access password for: " + documentName);
        mailAction.setParameterValue(MailActionExecuter.PARAM_TEXT,
                "Your one-time access password for the shared document \"" + documentName + "\" is:\n\n"
                        + "Password: " + password + "\n\n"
                        + "Use this password along with your email address when accessing the link.");
        try {
            actionService.executeAction(mailAction, null);
        } catch (Exception e) {
            logger.warn("Failed to send password email to " + to + ": " + e.getMessage());
        }
    }
}
