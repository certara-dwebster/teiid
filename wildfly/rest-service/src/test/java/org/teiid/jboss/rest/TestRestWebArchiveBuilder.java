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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLStreamException;

import org.junit.Test;
import org.teiid.adminapi.Model.Type;
import org.teiid.adminapi.impl.ModelMetaData;
import org.teiid.adminapi.impl.VDBMetaData;
import org.teiid.adminapi.impl.VDBMetadataParser;
import org.teiid.core.util.UnitTestUtil;
import org.teiid.deployers.CompositeVDB;
import org.teiid.deployers.TestCompositeVDB;
import org.teiid.metadata.MetadataFactory;
import org.teiid.metadata.MetadataStore;
import org.teiid.metadata.Schema;
import org.teiid.query.metadata.QueryMetadataInterface;
import org.teiid.query.metadata.TransformationMetadata;
import org.teiid.query.parser.TestDDLParser;
import org.teiid.query.unittest.RealMetadataFactory;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.models.OpenAPI;

@SuppressWarnings("nls")
public class TestRestWebArchiveBuilder {

    private static class ASMUtilities {

        public static Class<?> defineClass(String name, byte[] bytes) {
            return new TestClassLoader(TestClassLoader.class.getClassLoader()).defineClassForName(name, bytes);
        }

        private static  class TestClassLoader extends ClassLoader {

            public TestClassLoader(ClassLoader classLoader) {
                super(classLoader);
            }

            public Class<?> defineClassForName(String name, byte[] data) {
                return this.defineClass(name, data, 0, data.length);
            }

        }
    }

    private VDBMetaData getTestVDBMetaData() throws FileNotFoundException, XMLStreamException {
        VDBMetaData vdb = VDBMetadataParser.unmarshall(new FileInputStream(UnitTestUtil.getTestDataFile("sample-vdb.xml")));
        MetadataStore ms = new MetadataStore();
        for (ModelMetaData model: vdb.getModelMetaDatas().values()) {
            MetadataFactory mf = TestDDLParser.helpParse(model.getSchemaText(), model.getName());
            ms.addSchema(mf.getSchema());
        }

        TransformationMetadata metadata = RealMetadataFactory.createTransformationMetadata(ms, "Rest");
        vdb.addAttachment(QueryMetadataInterface.class, metadata);
        vdb.addAttachment(TransformationMetadata.class, metadata);
        vdb.addAttachment(MetadataStore.class, ms);
        return vdb;
    }

    @Test
    public void testBuildArchive() throws Exception {

        VDBMetaData vdb = getTestVDBMetaData();
        RestASMBasedWebArchiveBuilder builder = new RestASMBasedWebArchiveBuilder();
        byte[] contents = builder.getContent(vdb, "vdb");

        ArrayList<String> files = new ArrayList<String>();
        files.add("WEB-INF/web.xml");
        files.add("WEB-INF/jboss-web.xml");
        files.add("WEB-INF/classes/org/teiid/jboss/rest/View.class");
        files.add("WEB-INF/classes/org/teiid/jboss/rest/TeiidRestApplication.class");
        files.add("WEB-INF/classes/org/teiid/jboss/rest/Bootstrap.class");
        files.add("META-INF/MANIFEST.MF");

        files.add("api.html");
        files.add("images/teiid_logo_450px.png");

        files.add("swagger/swagger-ui-bundle.js");
        files.add("swagger/swagger-ui.css");
        files.add("swagger/favicon-16x16.png");
        files.add("swagger/favicon-32x32.png");

        ZipInputStream zipIn = new ZipInputStream(new ByteArrayInputStream(contents));
        ZipEntry ze;
        while ((ze = zipIn.getNextEntry()) != null) {
            assertTrue(files.contains(ze.getName()));
            zipIn.closeEntry();
        }
    }

    @Test
    public void testBuildArchiveSwagger() throws Exception {

        VDBMetaData vdb = getTestVDBMetaData();
        RestASMBasedWebArchiveBuilder builder = new RestASMBasedWebArchiveBuilder();

        MetadataStore metadataStore = vdb.getAttachment(TransformationMetadata.class).getMetadataStore();
        for (ModelMetaData model:vdb.getModelMetaDatas().values()) {
            Schema schema = metadataStore.getSchema(model.getName());
            byte[] viewContents = builder.getViewClass(vdb.getName(), vdb.getVersion(), model.getName(), schema, false);
            if (viewContents != null){
                Class<?> cls = ASMUtilities.defineClass("org.teiid.jboss.rest.View", viewContents);

                Set<Annotation> annotationSet = new HashSet<Annotation>();
                for(Annotation annotation : cls.getAnnotations()) {
                    annotationSet.add(annotation);
                }
                assertEquals(2, annotationSet.size());

                for(Method m : cls.getMethods()){
                    if(m.getName().equals("g1Tableapplication_xml")){
                        Operation annotation = m.getAnnotation(Operation.class);
                        assertEquals("g1Table", annotation.summary());

                    } else if(m.getName().equals("sqlQueryxml")){
                        Operation annotation = m.getAnnotation(Operation.class);
                        assertEquals("xml", annotation.summary());

                    } else if(m.getName().equals("sqlQueryjson")){
                        Operation annotation = m.getAnnotation(Operation.class);
                        assertEquals("json", annotation.summary());

                    }
                }
            }
        }
    }

    @Test
    public void testBootstrapServletClass() throws InstantiationException, IllegalAccessException {

        RestASMBasedWebArchiveBuilder builder = new RestASMBasedWebArchiveBuilder();
        byte[] bytes = builder.getBootstrapServletClass("vdbName", "", "version", new String[]{"http"}, "baseUrl", "packages", true);
        Class<?> cls = ASMUtilities.defineClass("org.teiid.jboss.rest.Bootstrap", bytes);
        Object obj = cls.newInstance();
        assertEquals(cls, obj.getClass());
    }


    @Test
    public void testOtherModels() throws Exception {

        MetadataStore ms = new MetadataStore();

        CompositeVDB vdb = TestCompositeVDB.createCompositeVDB(ms, "x");
        vdb.getVDB().addProperty("{http://teiid.org/rest}auto-generate", "true");
        ModelMetaData model = new ModelMetaData();
        model.setName("other");
        model.setModelType(Type.OTHER);
        vdb.getVDB().addModel(model);

        RestASMBasedWebArchiveBuilder builder = new RestASMBasedWebArchiveBuilder();
        builder.getContent(vdb.getVDB(), "vdb");
    }

    /**
     * Loads the generated classes the way the container would, to make sure the
     * generated bytecode is consistent with the compiled provider (jakarta namespace)
     * and that the OpenAPI description can be built from it.
     */
    @Test
    public void testGeneratedClassesAndOpenApi() throws Exception {
        VDBMetaData vdb = getTestVDBMetaData();
        RestASMBasedWebArchiveBuilder builder = new RestASMBasedWebArchiveBuilder();
        MetadataStore metadataStore = vdb.getAttachment(TransformationMetadata.class).getMetadataStore();

        Schema schema = metadataStore.getSchema("View");
        byte[] viewContents = builder.getViewClass(vdb.getName(), vdb.getVersion(), "View", schema, false);
        Class<?> view = ASMUtilities.defineClass("org.teiid.jboss.rest.View", viewContents);

        //the JAX-RS annotations must be the jakarta ones, or the container ignores them
        assertNotNull(view.getAnnotation(jakarta.ws.rs.Path.class));
        Method get = null;
        for (Method m : view.getMethods()) {
            if (m.getName().equals("g1Tableapplication_xml")) {
                get = m;
            }
        }
        assertNotNull(get);
        assertNotNull(get.getAnnotation(jakarta.ws.rs.GET.class));
        assertEquals("g1/{p1}", get.getAnnotation(jakarta.ws.rs.Path.class).value());
        assertEquals(jakarta.ws.rs.core.StreamingOutput.class, get.getReturnType());

        //the application must instantiate and register the view
        ArrayList<String> models = new ArrayList<String>();
        models.add("View");
        byte[] appContents = builder.getApplicationClass(models);
        ClassLoader loader = new ClassLoader(TestRestWebArchiveBuilder.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if (name.equals("org.teiid.jboss.rest.View")) {
                    return defineClass(name, viewContents, 0, viewContents.length);
                }
                if (name.equals("org.teiid.jboss.rest.TeiidRestApplication")) {
                    return defineClass(name, appContents, 0, appContents.length);
                }
                throw new ClassNotFoundException(name);
            }
        };
        jakarta.ws.rs.core.Application app = (jakarta.ws.rs.core.Application)
                Class.forName("org.teiid.jboss.rest.TeiidRestApplication", true, loader).getDeclaredConstructor().newInstance();
        assertEquals(1, app.getSingletons().size());
        Class<?> registered = app.getSingletons().iterator().next().getClass();
        assertEquals("org.teiid.jboss.rest.View", registered.getName());

        //and the OpenAPI document is built from it
        Set<Class<?>> classes = new HashSet<Class<?>>();
        classes.add(registered);
        OpenAPI api = TeiidOpenApiServlet.buildOpenApi("sample API", "1", "desc", "/sample_1", classes);
        assertEquals("sample API", api.getInfo().getTitle());
        assertEquals("/sample_1", api.getServers().get(0).getUrl());
        assertNotNull(api.getPaths().get("/View/g1/{p1}"));
        assertEquals("g1Table", api.getPaths().get("/View/g1/{p1}").getGet().getSummary());
        assertNotNull(api.getPaths().get("/View/g2"));
    }

    private String getEntry(byte[] contents, String name) throws Exception {
        ZipInputStream zipIn = new ZipInputStream(new ByteArrayInputStream(contents));
        ZipEntry ze;
        while ((ze = zipIn.getNextEntry()) != null) {
            if (ze.getName().equals(name)) {
                return new String(zipIn.readAllBytes(), "UTF-8");
            }
        }
        throw new AssertionError(name + " not found");
    }

    @Test
    public void testDefaultSecurity() throws Exception {
        byte[] contents = new RestASMBasedWebArchiveBuilder().getContent(getTestVDBMetaData(), "vdb");

        //the endpoint requires the rest role
        String webXml = getEntry(contents, "WEB-INF/web.xml");
        assertTrue(webXml, webXml.contains("<auth-constraint>"));
        assertTrue(webXml, webXml.contains("<role-name>rest</role-name>"));
        assertTrue(webXml, webXml.contains("<auth-method>BASIC</auth-method>"));
        assertFalse(webXml, webXml.contains("${"));

        //no legacy JAAS domain, so the container default (Elytron) domain applies
        String jbossWeb = getEntry(contents, "WEB-INF/jboss-web.xml");
        assertFalse(jbossWeb, jbossWeb.contains("jaas"));
        assertFalse(jbossWeb, jbossWeb.contains("security-domain"));
        assertFalse(jbossWeb, jbossWeb.contains("${"));
    }

    @Test
    public void testNamedSecurityDomain() throws Exception {
        VDBMetaData vdb = getTestVDBMetaData();
        vdb.addProperty("{http://teiid.org/rest}security-domain", "my-domain");
        byte[] contents = new RestASMBasedWebArchiveBuilder().getContent(vdb, "vdb");

        String jbossWeb = getEntry(contents, "WEB-INF/jboss-web.xml");
        assertTrue(jbossWeb, jbossWeb.contains("<security-domain>my-domain</security-domain>"));
        assertFalse(jbossWeb, jbossWeb.contains("jaas"));
    }}
