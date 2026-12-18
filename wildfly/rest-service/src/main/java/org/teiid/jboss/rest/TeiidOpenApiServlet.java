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
package org.teiid.jboss.rest;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.core.Application;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.jaxrs2.Reader;
import io.swagger.v3.oas.integration.SwaggerConfiguration;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;

/**
 * Serves the OpenAPI 3 description of the generated REST application as
 * <code>openapi.json</code> or <code>openapi.yaml</code>.
 * <p>
 * The document is built directly from the classes registered with the JAX-RS
 * application named by the <code>jakarta.ws.rs.Application</code> context parameter, rather than by
 * scanning the class path, so it only needs the generated view classes.
 */
public class TeiidOpenApiServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    static final String APPLICATION_PARAM = "jakarta.ws.rs.Application"; //$NON-NLS-1$

    private transient volatile String json;
    private transient volatile String yaml;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        boolean useYaml = req.getServletPath().endsWith(".yaml"); //$NON-NLS-1$
        String body;
        try {
            body = getDocument(req.getContextPath(), useYaml);
        } catch (Exception e) {
            throw new ServletException(e);
        }
        resp.setContentType(useYaml ? "application/yaml" : "application/json"); //$NON-NLS-1$ //$NON-NLS-2$
        resp.setCharacterEncoding("UTF-8"); //$NON-NLS-1$
        resp.getWriter().write(body);
    }

    private String getDocument(String contextPath, boolean useYaml) throws Exception {
        String result = useYaml ? yaml : json;
        if (result == null) {
            synchronized (this) {
                OpenAPI api = buildOpenApi(contextPath);
                json = Json.pretty(api);
                yaml = Yaml.pretty(api);
            }
            result = useYaml ? yaml : json;
        }
        return result;
    }

    private OpenAPI buildOpenApi(String contextPath) throws Exception {
        return buildOpenApi(getInitParameter("title"), getInitParameter("version"), //$NON-NLS-1$ //$NON-NLS-2$
                getInitParameter("description"), contextPath, getResourceClasses()); //$NON-NLS-1$
    }

    static OpenAPI buildOpenApi(String title, String version, String description, String contextPath,
            Set<Class<?>> classes) {
        Info info = new Info();
        info.setTitle(title);
        info.setVersion(version);
        info.setDescription(description);

        OpenAPI base = new OpenAPI();
        base.setInfo(info);
        SwaggerConfiguration config = new SwaggerConfiguration().openAPI(base);

        OpenAPI api = new Reader(config).read(classes);

        //the server is relative to the host serving the document
        Server server = new Server();
        server.setUrl(contextPath == null || contextPath.isEmpty() ? "/" : contextPath); //$NON-NLS-1$
        api.setServers(Collections.singletonList(server));
        return api;
    }

    private Set<Class<?>> getResourceClasses() throws Exception {
        String appClass = getServletContext().getInitParameter(APPLICATION_PARAM);
        Set<Class<?>> classes = new LinkedHashSet<Class<?>>();
        if (appClass == null) {
            return classes;
        }
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        Application app = (Application) Class.forName(appClass, true, loader).getDeclaredConstructor().newInstance();
        for (Object singleton : app.getSingletons()) {
            classes.add(singleton.getClass());
        }
        classes.addAll(app.getClasses());
        return classes;
    }

}
