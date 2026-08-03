package org.alfresco.securesharing;

import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.StoreRef;
import org.alfresco.securesharing.model.ShareLink;
import org.alfresco.securesharing.model.ShareLinkRequest;
import org.alfresco.securesharing.service.SecureShareService;
import org.alfresco.securesharing.service.SecureSharingException;
import org.alfresco.securesharing.webscript.CreateShareLinkWebScript;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.extensions.webscripts.Cache;
import org.springframework.extensions.webscripts.Status;
import org.springframework.extensions.webscripts.WebScriptRequest;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class CreateShareLinkWebScriptTest {

    private CreateShareLinkWebScript webScript;

    @Mock private SecureShareService secureShareService;
    // RETURNS_DEEP_STUBS lets us stub req.getContent().getInputStream()
    // without needing to import or reference WebScriptContent directly
    @Mock(answer = Answers.RETURNS_DEEP_STUBS) private WebScriptRequest req;
    @Mock private Status status;
    @Mock private Cache cache;

    private final NodeRef testNode = new NodeRef(StoreRef.STORE_REF_WORKSPACE_SPACESSTORE, "abc-123");

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        webScript = new CreateShareLinkWebScript();
        webScript.setSecureShareService(secureShareService);
    }

    @Test
    public void validPublicRequest_returns201WithLink() throws Exception {
        String body = "{\"nodeRef\":\"" + testNode + "\",\"expiryDays\":7,\"accessType\":\"PUBLIC\"}";
        mockRequestBody(body);

        ShareLink link = buildShareLink("PUBLIC");
        when(secureShareService.createShareLink(any(NodeRef.class), any(ShareLinkRequest.class))).thenReturn(link);

        Map<String, Object> model = webScript.executeImpl(req, status, cache);

        verify(status).setCode(Status.STATUS_CREATED);
        assertNotNull(model.get("link"));
        assertEquals(link, model.get("link"));
    }

    @Test
    public void missingNodeRef_returns400() throws Exception {
        mockRequestBody("{\"expiryDays\":7,\"accessType\":\"PUBLIC\"}");

        Map<String, Object> model = webScript.executeImpl(req, status, cache);

        verify(status).setCode(Status.STATUS_BAD_REQUEST);
        assertTrue(model.containsKey("errorCode"));
        verifyNoInteractions(secureShareService);
    }

    @Test
    public void invalidJson_returns400() throws Exception {
        mockRequestBody("not-json");

        Map<String, Object> model = webScript.executeImpl(req, status, cache);

        verify(status).setCode(Status.STATUS_BAD_REQUEST);
        verifyNoInteractions(secureShareService);
    }

    @Test
    public void invalidAccessType_returns400() throws Exception {
        String body = "{\"nodeRef\":\"" + testNode + "\",\"expiryDays\":1,\"accessType\":\"UNKNOWN\"}";
        mockRequestBody(body);

        Map<String, Object> model = webScript.executeImpl(req, status, cache);

        verify(status).setCode(Status.STATUS_BAD_REQUEST);
        verifyNoInteractions(secureShareService);
    }

    @Test
    public void serviceThrowsInvalidRequest_returns400() throws Exception {
        String body = "{\"nodeRef\":\"" + testNode + "\",\"expiryDays\":0,\"accessType\":\"PUBLIC\"}";
        mockRequestBody(body);
        when(secureShareService.createShareLink(any(), any()))
                .thenThrow(new SecureSharingException(SecureSharingException.ErrorCode.INVALID_REQUEST, "bad input"));

        webScript.executeImpl(req, status, cache);

        verify(status).setCode(Status.STATUS_BAD_REQUEST);
    }

    @Test
    public void serviceThrowsAccessDenied_returns403() throws Exception {
        String body = "{\"nodeRef\":\"" + testNode + "\",\"expiryDays\":1,\"accessType\":\"PUBLIC\"}";
        mockRequestBody(body);
        when(secureShareService.createShareLink(any(), any()))
                .thenThrow(new SecureSharingException(SecureSharingException.ErrorCode.ACCESS_DENIED, "no permission"));

        webScript.executeImpl(req, status, cache);

        verify(status).setCode(Status.STATUS_FORBIDDEN);
    }

    @Test
    public void secureRequest_passesParsedEmailsToService() throws Exception {
        String body = "{\"nodeRef\":\"" + testNode + "\","
                + "\"expiryDays\":3,\"accessType\":\"SECURE\","
                + "\"allowedEmails\":[\"alice@example.com\",\"bob@example.com\"],"
                + "\"oneTimeUse\":true}";
        mockRequestBody(body);
        when(secureShareService.createShareLink(any(), any())).thenReturn(buildShareLink("SECURE"));

        webScript.executeImpl(req, status, cache);

        ArgumentCaptor<ShareLinkRequest> captor = ArgumentCaptor.forClass(ShareLinkRequest.class);
        verify(secureShareService).createShareLink(any(NodeRef.class), captor.capture());
        ShareLinkRequest captured = captor.getValue();
        assertEquals(ShareLinkRequest.AccessType.SECURE, captured.getAccessType());
        assertTrue(captured.isOneTimeUse());
        assertEquals(2, captured.getAllowedEmails().size());
        assertTrue(captured.getAllowedEmails().contains("alice@example.com"));
    }

    // --- helpers ---

    private void mockRequestBody(String body) throws Exception {
        InputStream stream = new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
        when(req.getContent().getInputStream()).thenReturn(stream);
    }

    private ShareLink buildShareLink(String accessType) {
        ShareLink link = new ShareLink();
        link.setToken("test-token-uuid");
        link.setNodeRef(testNode.toString());
        link.setAccessType(accessType);
        link.setOneTimeUse(false);
        link.setExpiryDate(new Date(System.currentTimeMillis() + 7 * 86_400_000L));
        link.setShareUrl("http://localhost:8080/alfresco/service/api/secure-sharing/share-links/test-token-uuid");
        link.setDocumentName("test-doc.pdf");
        return link;
    }
}
