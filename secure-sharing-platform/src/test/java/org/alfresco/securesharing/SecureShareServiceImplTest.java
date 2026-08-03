package org.alfresco.securesharing;

import org.alfresco.model.ContentModel;
import org.alfresco.service.cmr.action.Action;
import org.alfresco.service.cmr.action.ActionService;
import org.alfresco.service.cmr.attributes.AttributeService;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.NodeService;
import org.alfresco.service.cmr.repository.StoreRef;
import org.alfresco.service.cmr.security.AccessStatus;
import org.alfresco.service.cmr.security.PermissionService;
import org.alfresco.securesharing.model.ShareLink;
import org.alfresco.securesharing.model.ShareLinkRequest;
import org.alfresco.securesharing.service.SecureShareServiceImpl;
import org.alfresco.securesharing.service.SecureSharingException;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SecureShareServiceImplTest {

    private SecureShareServiceImpl service;

    @Mock private NodeService nodeService;
    @Mock private AttributeService attributeService;
    @Mock private ActionService actionService;
    @Mock private PermissionService permissionService;
    @Mock private Action mailAction;

    private final NodeRef testNode = new NodeRef(StoreRef.STORE_REF_WORKSPACE_SPACESSTORE, "test-uuid");

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        service = new SecureShareServiceImpl();
        service.setNodeService(nodeService);
        service.setAttributeService(attributeService);
        service.setActionService(actionService);
        service.setPermissionService(permissionService);
        service.setAlfrescoBaseUrl("http://localhost:8080/alfresco");

        when(nodeService.exists(testNode)).thenReturn(true);
        when(nodeService.getProperty(testNode, ContentModel.PROP_NAME)).thenReturn("test-doc.pdf");
        when(permissionService.hasPermission(testNode, PermissionService.READ)).thenReturn(AccessStatus.ALLOWED);
        when(actionService.createAction(anyString())).thenReturn(mailAction);
    }

    // --- createShareLink ---

    @Test
    public void createPublicLink_persistsAndReturnsToken() {
        ShareLinkRequest request = publicRequest(1, 0);

        ShareLink result = service.createShareLink(testNode, request);

        assertNotNull(result.getToken());
        assertFalse(result.getToken().isEmpty());
        assertTrue(result.getShareUrl().contains(result.getToken()));
        assertEquals("PUBLIC", result.getAccessType());
        assertFalse(result.isOneTimeUse());
        assertNotNull(result.getExpiryDate());
        assertTrue(result.getExpiryDate().after(new Date()));
        verify(attributeService).setAttribute(any(Serializable.class), eq("securesharing"), eq("links"), anyString());
    }

    @Test
    public void createSecureLink_generatesPasswordAndSendsEmails() {
        ShareLinkRequest request = secureRequest(0, 2, "alice@example.com", "bob@example.com");

        service.createShareLink(testNode, request);

        // 2 recipients × 2 emails (link + password) = 4 executions
        verify(actionService, times(4)).executeAction(eq(mailAction), isNull());
    }

    @Test
    public void createLink_expiryCalculatedCorrectly() {
        ShareLinkRequest request = publicRequest(3, 6);

        ShareLink result = service.createShareLink(testNode, request);

        long expectedMillis = System.currentTimeMillis() + (3L * 86_400_000) + (6L * 3_600_000);
        long delta = Math.abs(result.getExpiryDate().getTime() - expectedMillis);
        assertTrue("Expiry delta should be < 5s", delta < 5_000);
    }

    @Test(expected = SecureSharingException.class)
    public void createLink_nodeDoesNotExist_throwsInvalidRequest() {
        when(nodeService.exists(testNode)).thenReturn(false);
        service.createShareLink(testNode, publicRequest(1, 0));
    }

    @Test(expected = SecureSharingException.class)
    public void createLink_noPermission_throwsAccessDenied() {
        when(permissionService.hasPermission(testNode, PermissionService.READ)).thenReturn(AccessStatus.DENIED);
        service.createShareLink(testNode, publicRequest(1, 0));
    }

    @Test(expected = SecureSharingException.class)
    public void createLink_zeroExpiry_throwsInvalidRequest() {
        service.createShareLink(testNode, publicRequest(0, 0));
    }

    @Test(expected = SecureSharingException.class)
    public void createSecureLink_noEmails_throwsInvalidRequest() {
        ShareLinkRequest request = new ShareLinkRequest();
        request.setNodeRef(testNode.toString());
        request.setExpiryDays(1);
        request.setAccessType(ShareLinkRequest.AccessType.SECURE);
        service.createShareLink(testNode, request);
    }

    // --- resolveShareLink ---

    @Test
    public void resolvePublicLink_success() {
        String token = "test-token";
        when(attributeService.getAttribute("securesharing", "links", token))
                .thenReturn((Serializable) storedPublicLink(token, hoursFromNow(24)));

        ShareLink result = service.resolveShareLink(token, null, null);

        assertNotNull(result);
        assertEquals(testNode.toString(), result.getNodeRef());
    }

    @Test
    public void resolveSecureLink_validCredentials_success() {
        String token = "secure-token";
        String password = "correctPass1";
        String hash = service.hash(token, password);
        when(attributeService.getAttribute("securesharing", "links", token))
                .thenReturn((Serializable) storedSecureLink(token, hoursFromNow(24), hash, "alice@example.com"));

        ShareLink result = service.resolveShareLink(token, "alice@example.com", password);

        assertNotNull(result);
    }

    @Test
    public void resolveLink_expired_throwsExpired() {
        String token = "expired-token";
        when(attributeService.getAttribute("securesharing", "links", token))
                .thenReturn((Serializable) storedPublicLink(token, hoursFromNow(-1)));

        try {
            service.resolveShareLink(token, null, null);
            fail("Expected SecureSharingException");
        } catch (SecureSharingException e) {
            assertEquals(SecureSharingException.ErrorCode.EXPIRED, e.getErrorCode());
        }
    }

    @Test
    public void resolveLink_oneTimeAlreadyUsed_throwsAlreadyUsed() {
        String token = "used-token";
        Map<String, Serializable> data = storedPublicLink(token, hoursFromNow(24));
        data.put("oneTimeUse", true);
        data.put("accessed", true);
        when(attributeService.getAttribute("securesharing", "links", token))
                .thenReturn((Serializable) data);

        try {
            service.resolveShareLink(token, null, null);
            fail("Expected SecureSharingException");
        } catch (SecureSharingException e) {
            assertEquals(SecureSharingException.ErrorCode.ALREADY_USED, e.getErrorCode());
        }
    }

    @Test
    public void resolveSecureLink_emailNotAllowed_throwsAccessDenied() {
        String token = "s-token";
        String hash = service.hash(token, "pass");
        when(attributeService.getAttribute("securesharing", "links", token))
                .thenReturn((Serializable) storedSecureLink(token, hoursFromNow(24), hash, "allowed@example.com"));

        try {
            service.resolveShareLink(token, "other@example.com", "pass");
            fail("Expected SecureSharingException");
        } catch (SecureSharingException e) {
            assertEquals(SecureSharingException.ErrorCode.ACCESS_DENIED, e.getErrorCode());
        }
    }

    @Test
    public void resolveSecureLink_wrongPassword_throwsAccessDenied() {
        String token = "s-token2";
        String hash = service.hash(token, "correctPass");
        when(attributeService.getAttribute("securesharing", "links", token))
                .thenReturn((Serializable) storedSecureLink(token, hoursFromNow(24), hash, "alice@example.com"));

        try {
            service.resolveShareLink(token, "alice@example.com", "wrongPass");
            fail("Expected SecureSharingException");
        } catch (SecureSharingException e) {
            assertEquals(SecureSharingException.ErrorCode.ACCESS_DENIED, e.getErrorCode());
        }
    }

    @Test
    public void resolveLink_notFound_throwsNotFound() {
        when(attributeService.getAttribute("securesharing", "links", "ghost")).thenReturn(null);

        try {
            service.resolveShareLink("ghost", null, null);
            fail("Expected SecureSharingException");
        } catch (SecureSharingException e) {
            assertEquals(SecureSharingException.ErrorCode.NOT_FOUND, e.getErrorCode());
        }
    }

    @Test
    public void resolveOneTimeLink_marksAsAccessed() {
        String token = "otu-token";
        Map<String, Serializable> data = storedPublicLink(token, hoursFromNow(24));
        data.put("oneTimeUse", true);
        data.put("accessed", false);
        when(attributeService.getAttribute("securesharing", "links", token))
                .thenReturn((Serializable) data);

        service.resolveShareLink(token, null, null);

        verify(attributeService).setAttribute(any(Serializable.class), eq("securesharing"), eq("links"), eq(token));
    }

    // --- hash ---

    @Test
    public void hash_deterministicAndConsistent() {
        String h1 = service.hash("token", "password");
        String h2 = service.hash("token", "password");
        assertEquals(h1, h2);
        assertEquals(64, h1.length()); // SHA-256 hex = 64 chars
    }

    @Test
    public void hash_differentInputsProduceDifferentHashes() {
        assertNotEquals(service.hash("token", "pass1"), service.hash("token", "pass2"));
    }

    // --- helpers ---

    private ShareLinkRequest publicRequest(int days, int hours) {
        ShareLinkRequest r = new ShareLinkRequest();
        r.setNodeRef(testNode.toString());
        r.setExpiryDays(days);
        r.setExpiryHours(hours);
        r.setAccessType(ShareLinkRequest.AccessType.PUBLIC);
        return r;
    }

    private ShareLinkRequest secureRequest(int days, int hours, String... emails) {
        ShareLinkRequest r = new ShareLinkRequest();
        r.setNodeRef(testNode.toString());
        r.setExpiryDays(days);
        r.setExpiryHours(hours);
        r.setAccessType(ShareLinkRequest.AccessType.SECURE);
        r.setAllowedEmails(Arrays.asList(emails));
        return r;
    }

    private Map<String, Serializable> storedPublicLink(String token, Date expiry) {
        Map<String, Serializable> m = new HashMap<>();
        m.put("token", token);
        m.put("nodeRef", testNode.toString());
        m.put("expiryDate", expiry.getTime());
        m.put("accessType", "PUBLIC");
        m.put("oneTimeUse", false);
        m.put("accessed", false);
        m.put("allowedEmails", new java.util.ArrayList<>());
        m.put("createdBy", "admin");
        m.put("createdDate", System.currentTimeMillis());
        return m;
    }

    private Map<String, Serializable> storedSecureLink(String token, Date expiry, String passwordHash, String... emails) {
        Map<String, Serializable> m = storedPublicLink(token, expiry);
        m.put("accessType", "SECURE");
        m.put("passwordHash", passwordHash);
        m.put("allowedEmails", new java.util.ArrayList<>(Arrays.asList(emails)));
        return m;
    }

    private Date hoursFromNow(int hours) {
        return new Date(System.currentTimeMillis() + hours * 3_600_000L);
    }
}
