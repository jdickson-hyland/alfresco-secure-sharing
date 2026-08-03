package org.alfresco.securesharing.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Internal entity representing a persisted secure share link.
 * Serialised as a HashMap for storage in Alfresco's AttributeService.
 */
public class ShareLink implements Serializable {

    private static final long serialVersionUID = 1L;

    private static final String KEY_TOKEN         = "token";
    private static final String KEY_NODE_REF      = "nodeRef";
    private static final String KEY_EXPIRY_DATE   = "expiryDate";
    private static final String KEY_ACCESS_TYPE   = "accessType";
    private static final String KEY_ONE_TIME_USE  = "oneTimeUse";
    private static final String KEY_ACCESSED      = "accessed";
    private static final String KEY_ALLOWED_EMAILS = "allowedEmails";
    private static final String KEY_PASSWORD_HASH  = "passwordHash";
    private static final String KEY_CREATED_BY    = "createdBy";
    private static final String KEY_CREATED_DATE  = "createdDate";

    // Transient fields — populated after retrieval, not stored in AttributeService
    private String documentName;
    private String mimeType;
    private long size;
    private String shareUrl;

    private String token;
    private String nodeRef;
    private Date expiryDate;
    private String accessType;
    private boolean oneTimeUse;
    private boolean accessed;
    private List<String> allowedEmails = new ArrayList<>();
    private String passwordHash;
    private String createdBy;
    private Date createdDate;

    public Map<String, Serializable> toMap() {
        HashMap<String, Serializable> map = new HashMap<>();
        map.put(KEY_TOKEN, token);
        map.put(KEY_NODE_REF, nodeRef);
        map.put(KEY_EXPIRY_DATE, expiryDate != null ? expiryDate.getTime() : null);
        map.put(KEY_ACCESS_TYPE, accessType);
        map.put(KEY_ONE_TIME_USE, oneTimeUse);
        map.put(KEY_ACCESSED, accessed);
        map.put(KEY_ALLOWED_EMAILS, new ArrayList<>(allowedEmails));
        map.put(KEY_PASSWORD_HASH, passwordHash);
        map.put(KEY_CREATED_BY, createdBy);
        map.put(KEY_CREATED_DATE, createdDate != null ? createdDate.getTime() : null);
        return map;
    }

    @SuppressWarnings("unchecked")
    public static ShareLink fromMap(Map<String, Serializable> map) {
        ShareLink link = new ShareLink();
        link.token        = (String) map.get(KEY_TOKEN);
        link.nodeRef      = (String) map.get(KEY_NODE_REF);
        Long expiryMillis = (Long) map.get(KEY_EXPIRY_DATE);
        link.expiryDate   = expiryMillis != null ? new Date(expiryMillis) : null;
        link.accessType   = (String) map.get(KEY_ACCESS_TYPE);
        Boolean otu       = (Boolean) map.get(KEY_ONE_TIME_USE);
        link.oneTimeUse   = otu != null && otu;
        Boolean acc       = (Boolean) map.get(KEY_ACCESSED);
        link.accessed     = acc != null && acc;
        Object emails     = map.get(KEY_ALLOWED_EMAILS);
        link.allowedEmails = emails instanceof List ? (List<String>) emails : new ArrayList<>();
        link.passwordHash  = (String) map.get(KEY_PASSWORD_HASH);
        link.createdBy     = (String) map.get(KEY_CREATED_BY);
        Long createdMillis = (Long) map.get(KEY_CREATED_DATE);
        link.createdDate   = createdMillis != null ? new Date(createdMillis) : null;
        return link;
    }

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }

    public String getNodeRef() { return nodeRef; }
    public void setNodeRef(String nodeRef) { this.nodeRef = nodeRef; }

    public Date getExpiryDate() { return expiryDate; }
    public void setExpiryDate(Date expiryDate) { this.expiryDate = expiryDate; }

    public String getAccessType() { return accessType; }
    public void setAccessType(String accessType) { this.accessType = accessType; }

    public boolean isOneTimeUse() { return oneTimeUse; }
    public void setOneTimeUse(boolean oneTimeUse) { this.oneTimeUse = oneTimeUse; }

    public boolean isAccessed() { return accessed; }
    public void setAccessed(boolean accessed) { this.accessed = accessed; }

    public List<String> getAllowedEmails() { return allowedEmails; }
    public void setAllowedEmails(List<String> allowedEmails) { this.allowedEmails = allowedEmails; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public Date getCreatedDate() { return createdDate; }
    public void setCreatedDate(Date createdDate) { this.createdDate = createdDate; }

    public String getDocumentName() { return documentName; }
    public void setDocumentName(String documentName) { this.documentName = documentName; }

    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }

    public long getSize() { return size; }
    public void setSize(long size) { this.size = size; }

    public String getShareUrl() { return shareUrl; }
    public void setShareUrl(String shareUrl) { this.shareUrl = shareUrl; }
}
