package org.hzos.identity;

import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Minimal OAuth 2.0 authorization-code + PKCE S256 helper. It does not know
 * Meta endpoints, exchange tokens, or claim that a user is authenticated.
 */
public final class BrowserOAuthPkceFlow implements AuthFlow {
    private static final String PENDING_RECORD = "oauth_pending_v1";
    private static final int RANDOM_BYTES = 32;

    private final TokenVault vault;
    private final SecureRandom random = new SecureRandom();

    public BrowserOAuthPkceFlow(TokenVault vault) {
        if (vault == null) throw new IllegalArgumentException("vault is required");
        this.vault = vault;
    }

    @Override
    public Uri begin(AuthorizationRequest request) throws Exception {
        if (request == null) throw new IllegalArgumentException("request is required");
        byte[] stateBytes = new byte[RANDOM_BYTES];
        byte[] verifierBytes = new byte[RANDOM_BYTES];
        random.nextBytes(stateBytes);
        random.nextBytes(verifierBytes);
        String state = base64Url(stateBytes);
        String verifier = base64Url(verifierBytes);
        Arrays.fill(stateBytes, (byte) 0);
        Arrays.fill(verifierBytes, (byte) 0);

        String challenge = base64Url(MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        savePending(new Pending(state, verifier, request.redirectUri.toString()));

        return request.authorizationEndpoint.buildUpon()
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("client_id", request.clientId)
                .appendQueryParameter("redirect_uri", request.redirectUri.toString())
                .appendQueryParameter("scope", request.scope)
                .appendQueryParameter("state", state)
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .build();
    }

    @Override
    public AuthorizationResult consumeRedirect(Uri callback) throws Exception {
        if (callback == null) return null;
        Pending pending = loadPending();
        if (pending == null || !sameRedirectBase(callback, Uri.parse(pending.redirectUri))) {
            return null;
        }

        String returnedState = callback.getQueryParameter("state");
        if (!constantTimeEquals(pending.state, returnedState)) {
            return null;
        }

        vault.remove(PENDING_RECORD);
        String error = callback.getQueryParameter("error");
        if (error != null) {
            return new AuthorizationResult(null, null, error);
        }
        String code = callback.getQueryParameter("code");
        if (code == null || code.isEmpty()) {
            return new AuthorizationResult(null, null, "malformed_response");
        }
        return new AuthorizationResult(code, pending.verifier, null);
    }

    private void savePending(Pending pending)
            throws IOException, GeneralSecurityException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeUTF(pending.state);
            output.writeUTF(pending.verifier);
            output.writeUTF(pending.redirectUri);
        }
        vault.put(PENDING_RECORD, bytes.toByteArray());
    }

    private Pending loadPending() throws IOException, GeneralSecurityException {
        byte[] encoded = vault.get(PENDING_RECORD);
        if (encoded == null) return null;
        try (DataInputStream input =
                     new DataInputStream(new ByteArrayInputStream(encoded))) {
            Pending result = new Pending(input.readUTF(), input.readUTF(),
                    input.readUTF());
            if (input.available() != 0) {
                throw new IOException("pending authorization record has trailing data");
            }
            return result;
        }
    }

    private static boolean sameRedirectBase(Uri callback, Uri registered) {
        Uri callbackBase = callback.buildUpon().clearQuery().fragment(null).build();
        return registered.buildUpon().clearQuery().fragment(null).build()
                .equals(callbackBase);
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) return false;
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String base64Url(byte[] value) {
        return Base64.encodeToString(value,
                Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private static final class Pending {
        final String state;
        final String verifier;
        final String redirectUri;

        Pending(String state, String verifier, String redirectUri) {
            this.state = state;
            this.verifier = verifier;
            this.redirectUri = redirectUri;
        }
    }
}