/*
 * Copyright Red Hat, Inc. and/or its affiliates
 * and other contributors as indicated by the @author tags and
 * the COPYRIGHT.txt file distributed with this work.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.teiid.core.util;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Minimal OAuth 1.0a (RFC 5849) client side request signer using HMAC-SHA1.
 * <p>
 * Only the client-side Authorization header creation is supported, which is all that
 * is needed to call an OAuth 1.0a protected resource or to run the token acquisition flow.
 */
@SuppressWarnings("nls")
public final class OAuth1Util {

    public static final String OAUTH_CONSUMER_KEY = "oauth_consumer_key";
    public static final String OAUTH_TOKEN = "oauth_token";
    public static final String OAUTH_TOKEN_SECRET = "oauth_token_secret";
    public static final String OAUTH_SIGNATURE_METHOD = "oauth_signature_method";
    public static final String OAUTH_SIGNATURE = "oauth_signature";
    public static final String OAUTH_TIMESTAMP = "oauth_timestamp";
    public static final String OAUTH_NONCE = "oauth_nonce";
    public static final String OAUTH_VERSION = "oauth_version";
    public static final String OAUTH_CALLBACK = "oauth_callback";
    public static final String OAUTH_VERIFIER = "oauth_verifier";

    private static final String HMAC_SHA1 = "HmacSHA1";
    private static final SecureRandom RANDOM = new SecureRandom();

    private OAuth1Util() {
    }

    /**
     * Create the value of an OAuth 1.0a Authorization header.
     *
     * @param consumerKey the consumer key
     * @param consumerSecret the consumer secret
     * @param token the request or access token, or null when none exists yet
     * @param tokenSecret the token secret, or null
     * @param method the HTTP method
     * @param requestURI the request URI, any query parameters are included in the signature
     * @param extraParams additional oauth_* protocol parameters (for example oauth_callback or oauth_verifier)
     *   and/or form encoded body parameters that must be part of the signature, may be null
     */
    public static String createAuthorizationHeader(String consumerKey, String consumerSecret,
            String token, String tokenSecret, String method, String requestURI,
            Map<String, String> extraParams) {
        return createAuthorizationHeader(consumerKey, consumerSecret, token, tokenSecret, method,
                requestURI, extraParams, Long.toString(System.currentTimeMillis() / 1000), newNonce());
    }

    static String createAuthorizationHeader(String consumerKey, String consumerSecret,
            String token, String tokenSecret, String method, String requestURI,
            Map<String, String> extraParams, String timestamp, String nonce) {
        Map<String, String> oauthParams = new LinkedHashMap<String, String>();
        oauthParams.put(OAUTH_CONSUMER_KEY, consumerKey);
        if (token != null) {
            oauthParams.put(OAUTH_TOKEN, token);
        }
        oauthParams.put(OAUTH_SIGNATURE_METHOD, "HMAC-SHA1");
        oauthParams.put(OAUTH_TIMESTAMP, timestamp);
        oauthParams.put(OAUTH_NONCE, nonce);
        oauthParams.put(OAUTH_VERSION, "1.0");

        List<String[]> signedParams = new ArrayList<String[]>();
        List<String[]> headerParams = new ArrayList<String[]>();
        for (Map.Entry<String, String> entry : oauthParams.entrySet()) {
            signedParams.add(new String[] {entry.getKey(), entry.getValue()});
            headerParams.add(new String[] {entry.getKey(), entry.getValue()});
        }
        if (extraParams != null) {
            for (Map.Entry<String, String> entry : extraParams.entrySet()) {
                signedParams.add(new String[] {entry.getKey(), entry.getValue()});
                if (entry.getKey().startsWith("oauth_")) {
                    headerParams.add(new String[] {entry.getKey(), entry.getValue()});
                }
            }
        }

        URI uri;
        try {
            uri = new URI(requestURI);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
        String rawQuery = uri.getRawQuery();
        if (rawQuery != null && !rawQuery.isEmpty()) {
            for (String pair : rawQuery.split("&")) {
                if (pair.isEmpty()) {
                    continue;
                }
                int idx = pair.indexOf('=');
                String name = idx < 0 ? pair : pair.substring(0, idx);
                String value = idx < 0 ? "" : pair.substring(idx + 1);
                signedParams.add(new String[] {decode(name), decode(value)});
            }
        }

        String baseString = method.toUpperCase(Locale.ROOT) + "&" + encode(baseURI(uri)) + "&"
                + encode(normalize(signedParams));
        String key = encode(consumerSecret) + "&" + (tokenSecret == null ? "" : encode(tokenSecret));
        String signature = sign(baseString, key);

        StringBuilder header = new StringBuilder("OAuth ");
        for (String[] param : headerParams) {
            header.append(encode(param[0])).append("=\"").append(encode(param[1])).append("\", ");
        }
        header.append(OAUTH_SIGNATURE).append("=\"").append(encode(signature)).append('"');
        return header.toString();
    }

    /**
     * Parse an application/x-www-form-urlencoded string, as returned by the token endpoints.
     */
    public static Map<String, String> parseForm(String form) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        if (form == null) {
            return result;
        }
        for (String pair : form.trim().split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int idx = pair.indexOf('=');
            if (idx < 0) {
                result.put(decode(pair), "");
            } else {
                result.put(decode(pair.substring(0, idx)), decode(pair.substring(idx + 1)));
            }
        }
        return result;
    }

    /**
     * RFC 3986 percent encoding, only unreserved characters are left as is.
     */
    public static String encode(String value) {
        if (value == null) {
            return "";
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder(bytes.length);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                sb.append((char) c);
            } else {
                sb.append('%');
                sb.append(Character.toUpperCase(Character.forDigit(c >> 4, 16)));
                sb.append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
        return sb.toString();
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String baseURI(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        StringBuilder sb = new StringBuilder(scheme).append("://").append(host);
        if (port != -1 && !(port == 80 && "http".equals(scheme)) && !(port == 443 && "https".equals(scheme))) {
            sb.append(':').append(port);
        }
        String path = uri.getRawPath();
        sb.append(path == null || path.isEmpty() ? "/" : path);
        return sb.toString();
    }

    private static String normalize(List<String[]> params) {
        List<String[]> encoded = new ArrayList<String[]>(params.size());
        for (String[] param : params) {
            encoded.add(new String[] {encode(param[0]), encode(param[1])});
        }
        Collections.sort(encoded, (a, b) -> {
            int result = a[0].compareTo(b[0]);
            return result != 0 ? result : a[1].compareTo(b[1]);
        });
        StringBuilder sb = new StringBuilder();
        for (String[] param : encoded) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(param[0]).append('=').append(param[1]);
        }
        return sb.toString();
    }

    private static String sign(String baseString, String key) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA1);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_SHA1));
            return java.util.Base64.getEncoder().encodeToString(mac.doFinal(baseString.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String newNonce() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }
}
