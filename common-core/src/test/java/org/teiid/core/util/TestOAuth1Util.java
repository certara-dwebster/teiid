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

import static org.junit.Assert.*;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

@SuppressWarnings("nls")
public class TestOAuth1Util {

    /**
     * The worked example from the Twitter "Creating a signature" documentation, which
     * exercises query and body parameters, percent encoding and a token secret.
     * The expected value was cross-checked with an independent HMAC-SHA1 computation.
     */
    @Test public void testKnownSignature() {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("status", "Hello Ladies + Gentlemen, a signed OAuth request!");

        String header = OAuth1Util.createAuthorizationHeader("xvz1evFS4wEEPTGEFPHBog",
                "kAcSOqF21Fu85e7zjz7ZN2U4ZRhfV3WpwPAoE3Z7kBw",
                "370773112-GmHxMAgYyLbNEtIKZeRNFsMKPR9EyMZeS9weJAEb",
                "LswwdoUaIvS8ltyTt5jkRh4J50vUPVVHtR2YPi5kE",
                "POST", "https://api.twitter.com/1.1/statuses/update.json?include_entities=true",
                body, "1318622958", "kYjzVBB8Y0ZFabxSWbWovY3uYSQ2pTgmZeNu2VS4cg");

        assertTrue(header, header.startsWith("OAuth "));
        assertTrue(header, header.contains("oauth_signature=\"hCtSmYh%2BiHYCEqBWrE7C7hYmtUk%3D\""));
        assertTrue(header, header.contains("oauth_consumer_key=\"xvz1evFS4wEEPTGEFPHBog\""));
        assertTrue(header, header.contains("oauth_signature_method=\"HMAC-SHA1\""));
        //non oauth body parameters are signed, but not sent in the header
        assertFalse(header, header.contains("status"));
    }

    @Test public void testExtraOAuthParamsInHeader() {
        Map<String, String> extra = new LinkedHashMap<String, String>();
        extra.put(OAuth1Util.OAUTH_CALLBACK, "oob");
        String header = OAuth1Util.createAuthorizationHeader("key", "secret", null, null, "POST",
                "http://example.com:80/request_token", extra);
        assertTrue(header, header.contains("oauth_callback=\"oob\""));
        assertFalse(header, header.contains("oauth_token="));
    }

    @Test public void testEncode() {
        assertEquals("a%20b%2Bc~-._%2F%C3%A9", OAuth1Util.encode("a b+c~-._/\u00e9"));
    }

    @Test public void testParseForm() {
        Map<String, String> result = OAuth1Util.parseForm("oauth_token=ab%2Bc&oauth_token_secret=xyz\n");
        assertEquals("ab+c", result.get("oauth_token"));
        assertEquals("xyz", result.get("oauth_token_secret"));
    }

}
