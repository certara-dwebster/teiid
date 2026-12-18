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
package org.teiid.oauth;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Scanner;

import org.apache.cxf.jaxrs.client.WebClient;
import org.apache.cxf.rs.security.oauth2.common.AccessTokenGrant;
import org.apache.cxf.rs.security.oauth2.common.ClientAccessToken;
import org.apache.cxf.rs.security.oauth2.grants.code.AuthorizationCodeGrant;
import org.teiid.core.util.OAuth1Util;
import org.teiid.core.util.ObjectConverterUtil;

@SuppressWarnings("nls")
public class OAuthUtil {
    public static final String OAUTH1_0_DOMAIN =
            "<security-domain name=\"oauth-security\">  \n" +
            "    <authentication>  \n" +
            "        <login-module code=\"org.teiid.jboss.oauth.OAuth10LoginModule\" flag=\"required\" module=\"org.jboss.teiid.security\">  \n" +
            "            <module-option name=\"consumer-key\" value=\"{0}\"/>  \n" +
            "            <module-option name=\"consumer-secret\" value=\"{1}\"/>  \n" +
            "            <module-option name=\"access-key\" value=\"{2}\"/>  \n" +
            "            <module-option name=\"access-secret\" value=\"{3}\"/>  \n" +
            "        </login-module>  \n" +
            "    </authentication>  \n" +
            "</security-domain> ";

    public static final String OAUTH2_0_DOMAIN =
            "<security-domain name=\"oauth2-security\">  \n" +
            "    <authentication>  \n" +
            "        <login-module code=\"org.teiid.jboss.oauth.OAuth20LoginModule\" flag=\"required\" module=\"org.jboss.teiid.security\">  \n" +
            "            <module-option name=\"client-id\" value=\"{0}\"/>  \n" +
            "            <module-option name=\"client-secret\" value=\"{1}\"/>  \n" +
            "            <module-option name=\"refresh-token\" value=\"{2}\"/>  \n" +
            "            <module-option name=\"access-token-uri\" value=\"{3}\"/>  \n" +
            "        </login-module>  \n" +
            "    </authentication>  \n" +
            "</security-domain> ";

    public static void main(String[] args) throws Exception {
        Scanner in = new Scanner(System.in);

        System.out.println("Select type of OAuth authentication");
        System.out.println("1) OAuth 1.0A");
        System.out.println("2) OAuth 2.0");
        System.out.println("3) OAuth 2.0 - Facebook");
        System.out.println();

        String input = in.nextLine();
        input = input.trim();

        switch(Integer.parseInt(input)) {
        case 1:
            oauth10Flow(in);
            break;
        case 2:
            oauth20Flow(in);
            break;
        case 3:
            oauth20FlowFacebook(in);
        }
        in.close();
    }

    private static void oauth10Flow(Scanner in) throws Exception, URISyntaxException {
        System.out.println("=== OAuth 1.0a Workflow ===");
        System.out.println();

        String consumerKey = getInput(in, "Enter the Consumer Key = ");
        String consumerSecret = getInput(in, "Enter the Consumer Secret = ");

        String requestURL = getInput(in, "Enter the Request Token URL = ");

        Map<String, String> callback = new LinkedHashMap<String, String>();
        callback.put(OAuth1Util.OAUTH_CALLBACK, "oob");
        Map<String, String> requestToken = postForToken(requestURL, OAuth1Util.createAuthorizationHeader(
                consumerKey, consumerSecret, null, null, "POST", requestURL, callback));
        String requestTokenValue = requestToken.get(OAuth1Util.OAUTH_TOKEN);
        String requestTokenSecret = requestToken.get(OAuth1Util.OAUTH_TOKEN_SECRET);
        System.out.println("Request Token  = " + requestTokenValue + " secret = " + requestTokenSecret);
        System.out.println("");

        String authorizeURL = getInput(in, "Enter the User Authorization URL = ");

        URI authenticateURL = new URI(authorizeURL + (authorizeURL.indexOf('?') < 0 ? "?" : "&")
                + OAuth1Util.OAUTH_TOKEN + "=" + OAuth1Util.encode(requestTokenValue));

        System.out.println("Cut & Paste the URL in a web browser, and Authticate");
        System.out.println("Authorize URL  = " + authenticateURL);
        System.out.println("");

        String authCode = getInput(in, "Enter Token Secret (Auth Code, Pin) from previous step = ");

        String accessTokenURL = getInput(in, "Enter the Access Token URL = ");

        Map<String, String> verifier = new LinkedHashMap<String, String>();
        verifier.put(OAuth1Util.OAUTH_VERIFIER, authCode);
        Map<String, String> accessToken = postForToken(accessTokenURL, OAuth1Util.createAuthorizationHeader(
                consumerKey, consumerSecret, requestTokenValue, requestTokenSecret, "POST", accessTokenURL, verifier));
        String accessTokenValue = accessToken.get(OAuth1Util.OAUTH_TOKEN);
        String accessTokenSecret = accessToken.get(OAuth1Util.OAUTH_TOKEN_SECRET);
        System.out.println("Access Token = " + accessTokenValue + " Secret = " + accessTokenSecret);
        System.out.println("");
        System.out.println("Add the following XML into your standalone-teiid.xml file in security-domains subsystem,\n"
                + "and configure data source securty to this domain");
        System.out.println("");
        System.out.println("");
        System.out.println(MessageFormat.format(OAUTH1_0_DOMAIN, consumerKey, consumerSecret, accessTokenValue, accessTokenSecret));
    }

    /**
     * POST (with an empty body) to an OAuth 1.0a token endpoint and parse the form encoded response.
     */
    private static Map<String, String> postForToken(String url, String authorizationHeader) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(0);
            connection.setRequestProperty("Authorization", authorizationHeader);
            connection.setRequestProperty("Accept", "*/*");
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String body = stream == null ? "" : new String(ObjectConverterUtil.convertToByteArray(stream), StandardCharsets.UTF_8);
            if (status >= 400) {
                throw new IOException("Token request to " + url + " failed with HTTP " + status + ": " + body);
            }
            Map<String, String> result = OAuth1Util.parseForm(body);
            if (result.get(OAuth1Util.OAUTH_TOKEN) == null || result.get(OAuth1Util.OAUTH_TOKEN_SECRET) == null) {
                throw new IOException("Unexpected token response from " + url + ": " + body);
            }
            return result;
        } finally {
            connection.disconnect();
        }
    }

    private static void oauth20Flow(Scanner in) throws Exception {
        System.out.println("=== OAuth 2.0 Workflow ===");
        System.out.println();

        String clientID = getInput(in, "Enter the Client ID = ");
        String clientSecret = getInput(in, "Enter the Client Secret = ");
        org.apache.cxf.rs.security.oauth2.client.Consumer consumer = new org.apache.cxf.rs.security.oauth2.client.Consumer(clientID,clientSecret);

        String authorizeURL = getInput(in, "Enter the User Authorization URL = ");
        String scope = getInput(in, "Enter scope (hit enter for none) = ", true);

        String callback = getInput(in, "Enter callback URL (default: urn:ietf:wg:oauth:2.0:oob) = ", true);
        if (callback == null) {
            callback = "urn:ietf:wg:oauth:2.0:oob";
        }

        URI authenticateURL = org.apache.cxf.rs.security.oauth2.client.OAuthClientUtils.getAuthorizationURI(authorizeURL,
                consumer.getClientId(),
                callback,
                "Auth URL",
                scope);

        System.out.println("Cut & Paste the URL in a web browser, and Authticate");
        System.out.println("Authorize URL  = " + authenticateURL.toASCIIString());
        System.out.println("");

        String authCode = getInput(in, "Enter Token Secret (Auth Code, Pin) from previous step = ");

        String accessTokenURL = getInput(in, "Enter the Access Token URL = ");
        WebClient client = WebClient.create(accessTokenURL);

        AccessTokenGrant grant = new AuthorizationCodeGrant(authCode, new URI(callback));
        ClientAccessToken clientToken = org.apache.cxf.rs.security.oauth2.client.OAuthClientUtils.getAccessToken(client, consumer, grant, null, false);
        System.out.println("Refresh Token="+clientToken.getRefreshToken());

        System.out.println("");
        System.out.println("Add the following XML into your standalone-teiid.xml file in security-domains subsystem,\n"
                + "and configure data source securty to this domain");
        System.out.println("");
        System.out.println("");
        System.out.println(MessageFormat.format(OAUTH2_0_DOMAIN, clientID, clientSecret,
                clientToken.getRefreshToken(), accessTokenURL));
    }

    private static void oauth20FlowFacebook(Scanner in) throws Exception {
        System.out.println("=== OAuth 2.0 - Facebook Workflow ===");
        System.out.println();

        String clientID = getInput(in, "Enter the App ID = ");
        String clientSecret = getInput(in, "Enter the App Secret = ");
        org.apache.cxf.rs.security.oauth2.client.Consumer consumer = new org.apache.cxf.rs.security.oauth2.client.Consumer(clientID,clientSecret);

        String authorizeURL = getInput(in, "Enter the User Authorization URL(default: https://www.facebook.com/v2.9/dialog/oauth) = ", true);
        if(authorizeURL == null) {
            authorizeURL = "https://www.facebook.com/v2.9/dialog/oauth";
        }

        String scope = getInput(in, "Enter scope (default: public_profile,user_friends,email,pages_manage_cta) = ", true);
        if(scope == null) {
            scope = "public_profile,user_friends,email,pages_manage_cta";
        }

        String callback = getInput(in, "Enter callback URL (the redirect url match the setting in your Facebook App) = ");

        URI authenticateURL = org.apache.cxf.rs.security.oauth2.client.OAuthClientUtils.getAuthorizationURI(authorizeURL,
                consumer.getClientId(),
                callback,
                "Auth URL",
                scope);

        System.out.println("Cut & Paste the URL in a web browser, and Authticate");
        System.out.println("Authorize URL  = " + authenticateURL.toASCIIString());
        System.out.println("");

        String authCode = getInput(in, "Enter Token Secret (Auth Code) from previous step = ");

        String accessTokenURL = getInput(in, "Enter the Access Token URL(default: https://graph.facebook.com/v2.9/oauth/access_token) = ", true);
        if(accessTokenURL == null) {
            accessTokenURL = "https://graph.facebook.com/v2.9/oauth/access_token";
        }

        System.out.println("Cut & Paste the URL in a web browser, and Get Access Token");
        System.out.println("Access Token URL  = " + accessTokenURL + "?client_id=" + clientID + "&client_secret=" + clientSecret + "&redirect_uri=" + callback + "&code=" + authCode);
        System.out.println("");

        String access_token = getInput(in, "Enter access_token from previous step = ");

        System.out.println("");
        System.out.println("Add the following XML into your standalone-teiid.xml file in security-domains subsystem,\n"
                + "and configure data source securty to this domain");
        System.out.println("");
        System.out.println("");
        System.out.println(MessageFormat.format(OAUTH2_0_DOMAIN, clientID, clientSecret, access_token, accessTokenURL));
    }

    public static String getInput(Scanner in, String message) throws Exception {
        return getInput(in, message, false);
    }

    public static String getInput(Scanner in, String message, boolean allowNull) throws Exception {
        while (true) {
            System.out.print(message);
            String input = in.nextLine();
            input = input.trim();
            if (input.length() > 1) {
                System.out.println("");
                return input;
            }

            if (allowNull) {
                System.out.println("");
                return null;
            }
        }
    }
}
