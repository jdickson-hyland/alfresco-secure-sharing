package org.alfresco.securesharing.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * DTO representing the payload for creating a secure share link.
 */
public class ShareLinkRequest implements Serializable {

    public enum AccessType {
        PUBLIC, SECURE
    }

    private String nodeRef;
    private int expiryDays;
    private int expiryHours;
    private AccessType accessType = AccessType.PUBLIC;
    private boolean oneTimeUse;
    private List<String> allowedEmails = new ArrayList<>();

    public String getNodeRef() { return nodeRef; }
    public void setNodeRef(String nodeRef) { this.nodeRef = nodeRef; }

    public int getExpiryDays() { return expiryDays; }
    public void setExpiryDays(int expiryDays) { this.expiryDays = expiryDays; }

    public int getExpiryHours() { return expiryHours; }
    public void setExpiryHours(int expiryHours) { this.expiryHours = expiryHours; }

    public AccessType getAccessType() { return accessType; }
    public void setAccessType(AccessType accessType) { this.accessType = accessType; }

    public boolean isOneTimeUse() { return oneTimeUse; }
    public void setOneTimeUse(boolean oneTimeUse) { this.oneTimeUse = oneTimeUse; }

    public List<String> getAllowedEmails() { return allowedEmails; }
    public void setAllowedEmails(List<String> allowedEmails) { this.allowedEmails = allowedEmails; }
}
