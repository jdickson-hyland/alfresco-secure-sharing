package org.alfresco.securesharing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.alfresco.model.ContentModel;
import org.alfresco.rad.test.AbstractAlfrescoIT;
import org.alfresco.rad.test.AlfrescoTestRunner;
import org.alfresco.repo.content.MimetypeMap;
import org.alfresco.repo.model.Repository;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.transaction.RetryingTransactionHelper.RetryingTransactionCallback;
import org.alfresco.securesharing.model.ShareLink;
import org.alfresco.securesharing.model.ShareLinkRequest;
import org.alfresco.securesharing.service.SecureShareService;
import org.alfresco.securesharing.service.SecureSharingException;
import org.alfresco.securesharing.service.SecureSharingException.ErrorCode;
import org.alfresco.service.ServiceRegistry;
import org.alfresco.service.cmr.repository.ChildAssociationRef;
import org.alfresco.service.cmr.repository.ContentWriter;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.namespace.NamespaceService;
import org.alfresco.service.namespace.QName;
import org.alfresco.util.GUID;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.context.ApplicationContext;

/**
 * In-container integration tests for {@link SecureShareService}, exercised against a live ACS
 * repository via the {@link AlfrescoTestRunner}. Each test creates a real content node in
 * Company Home and drives the service bean end to end (create / resolve / revoke).
 *
 * <p>Note: SECURE links generate a random password that is only emailed (stored as a SHA-256
 * hash), so the SECURE happy-path resolve cannot be asserted here — only its failure paths.</p>
 */
@RunWith(value = AlfrescoTestRunner.class)
public class SecureShareServiceIT extends AbstractAlfrescoIT {

    private SecureShareService secureShareService;
    private ServiceRegistry serviceRegistry;
    private Repository repositoryHelper;

    @Before
    public void setUp() {
        ApplicationContext ctx = getApplicationContext();
        secureShareService = (SecureShareService) ctx.getBean("org.alfresco.securesharing.SecureShareService");
        repositoryHelper = (Repository) ctx.getBean("repositoryHelper");
        serviceRegistry = getServiceRegistry();
        AuthenticationUtil.setFullyAuthenticatedUser(AuthenticationUtil.getAdminUserName());
    }

    // --- Tests ---

    @Test
    public void createAndResolvePublicLink() {
        NodeRef node = createTestNode("public");

        ShareLink created = inTxn(() -> secureShareService.createShareLink(node, publicRequest()));
        assertNotNull("token should be generated", created.getToken());
        assertNotNull("share URL should be populated", created.getShareUrl());
        assertTrue("share URL should embed the token", created.getShareUrl().contains(created.getToken()));

        ShareLink resolved = inTxn(() -> secureShareService.resolveShareLink(created.getToken(), null, null));
        assertEquals(node.toString(), resolved.getNodeRef());
        assertEquals("PUBLIC", resolved.getAccessType());
        assertNotNull("document name should be populated on resolve", resolved.getDocumentName());
    }

    @Test
    public void oneTimeLinkCannotBeResolvedTwice() {
        NodeRef node = createTestNode("one-time");

        ShareLink created = inTxn(() -> {
            ShareLinkRequest req = publicRequest();
            req.setOneTimeUse(true);
            return secureShareService.createShareLink(node, req);
        });
        final String token = created.getToken();

        // First resolve succeeds and consumes the one-time link.
        ShareLink first = inTxn(() -> secureShareService.resolveShareLink(token, null, null));
        assertEquals(node.toString(), first.getNodeRef());

        // Second resolve must fail as ALREADY_USED.
        assertErrorCode(ErrorCode.ALREADY_USED,
                () -> secureShareService.resolveShareLink(token, null, null));
    }

    @Test
    public void resolveUnknownTokenThrowsNotFound() {
        assertErrorCode(ErrorCode.NOT_FOUND,
                () -> secureShareService.resolveShareLink("does-not-exist-" + GUID.generate(), null, null));
    }

    @Test
    public void revokeMakesLinkNotFound() {
        NodeRef node = createTestNode("revoke");

        ShareLink created = inTxn(() -> secureShareService.createShareLink(node, publicRequest()));
        final String token = created.getToken();

        inTxn(() -> {
            secureShareService.revokeShareLink(token);
            return null;
        });

        assertErrorCode(ErrorCode.NOT_FOUND,
                () -> secureShareService.resolveShareLink(token, null, null));
    }

    @Test
    public void secureLinkWithoutEmailsIsInvalid() {
        NodeRef node = createTestNode("secure-no-emails");

        assertErrorCode(ErrorCode.INVALID_REQUEST, () -> {
            ShareLinkRequest req = publicRequest();
            req.setAccessType(ShareLinkRequest.AccessType.SECURE);
            req.setAllowedEmails(Collections.emptyList());
            return secureShareService.createShareLink(node, req);
        });
    }

    @Test
    public void secureLinkResolveWithoutAuthorisedEmailIsDenied() {
        NodeRef node = createTestNode("secure-denied");

        ShareLink created = inTxn(() -> {
            ShareLinkRequest req = publicRequest();
            req.setAccessType(ShareLinkRequest.AccessType.SECURE);
            req.setAllowedEmails(Collections.singletonList("authorised@example.com"));
            return secureShareService.createShareLink(node, req);
        });
        final String token = created.getToken();

        // Resolving a SECURE link without a matching email is denied (password is unknowable here).
        assertErrorCode(ErrorCode.ACCESS_DENIED,
                () -> secureShareService.resolveShareLink(token, "stranger@example.com", "whatever"));
    }

    @Test
    public void zeroExpiryIsInvalid() {
        NodeRef node = createTestNode("zero-expiry");

        assertErrorCode(ErrorCode.INVALID_REQUEST, () -> {
            ShareLinkRequest req = new ShareLinkRequest();
            req.setExpiryDays(0);
            req.setExpiryHours(0);
            req.setAccessType(ShareLinkRequest.AccessType.PUBLIC);
            return secureShareService.createShareLink(node, req);
        });
    }

    // --- Helpers ---

    /** A valid baseline request: PUBLIC access expiring in 24 hours. */
    private ShareLinkRequest publicRequest() {
        ShareLinkRequest req = new ShareLinkRequest();
        req.setExpiryHours(24);
        req.setAccessType(ShareLinkRequest.AccessType.PUBLIC);
        return req;
    }

    /** Creates a cm:content node with text content in Company Home and returns its NodeRef. */
    private NodeRef createTestNode(final String baseName) {
        return inTxn(() -> {
            NodeRef companyHome = repositoryHelper.getCompanyHome();
            String name = baseName + "-" + GUID.generate() + ".txt";
            Map<QName, Serializable> props = new HashMap<>();
            props.put(ContentModel.PROP_NAME, name);
            ChildAssociationRef childAssoc = serviceRegistry.getNodeService().createNode(
                    companyHome,
                    ContentModel.ASSOC_CONTAINS,
                    QName.createQName(NamespaceService.CONTENT_MODEL_1_0_URI, name),
                    ContentModel.TYPE_CONTENT,
                    props);
            NodeRef nodeRef = childAssoc.getChildRef();
            ContentWriter writer = serviceRegistry.getContentService()
                    .getWriter(nodeRef, ContentModel.PROP_CONTENT, true);
            writer.setMimetype(MimetypeMap.MIMETYPE_TEXT_PLAIN);
            writer.setEncoding("UTF-8");
            writer.putContent("Secure sharing integration test content");
            return nodeRef;
        });
    }

    /** Runs a unit of work in a repository transaction and returns its result. */
    private <T> T inTxn(RetryingTransactionCallback<T> callback) {
        return serviceRegistry.getTransactionService()
                .getRetryingTransactionHelper()
                .doInTransaction(callback);
    }

    /** Asserts that the callback fails with a {@link SecureSharingException} of the expected code. */
    private void assertErrorCode(ErrorCode expected, RetryingTransactionCallback<ShareLink> callback) {
        boolean thrown = false;
        try {
            inTxn(callback);
        } catch (SecureSharingException e) {
            thrown = true;
            assertEquals("unexpected error code", expected, e.getErrorCode());
        }
        assertTrue("expected SecureSharingException with code " + expected, thrown);
    }
}
