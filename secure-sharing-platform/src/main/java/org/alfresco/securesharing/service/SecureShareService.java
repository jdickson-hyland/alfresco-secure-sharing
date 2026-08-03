package org.alfresco.securesharing.service;

import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.securesharing.model.ShareLink;
import org.alfresco.securesharing.model.ShareLinkRequest;

/**
 * Service for creating and resolving secure document share links.
 */
public interface SecureShareService {

    /**
     * Creates a new share link for the given node.
     *
     * @param nodeRef the node to share
     * @param request link configuration (expiry, access type, allowed emails)
     * @return the persisted share link including generated token and URL
     */
    ShareLink createShareLink(NodeRef nodeRef, ShareLinkRequest request);

    /**
     * Resolves a share link by token, validating expiry and (for secure links) credentials.
     * Marks one-time links as used upon successful access.
     *
     * @param token    the unique share token
     * @param email    required for secure links — must be in the allowed list
     * @param password required for secure links — verified against the stored hash
     * @return the resolved link with document metadata populated
     * @throws SecureSharingException if the token is unknown, expired, already used, or credentials are invalid
     */
    ShareLink resolveShareLink(String token, String email, String password);

    /**
     * Revokes a share link, making it immediately inaccessible.
     *
     * @param token the share token to revoke
     */
    void revokeShareLink(String token);
}
