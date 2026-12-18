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
package org.teiid.translator.mongodb;

import static org.junit.Assert.assertEquals;

import com.mongodb.BasicDBObject;

/**
 * Compares documents as JSON independent of the formatting (whitespace) used by a
 * particular driver version's toString.
 */
final class JsonAssert {

    private JsonAssert() {
    }

    static void assertJsonEquals(String message, String expected, Object actual) {
        BasicDBObject actualDoc = actual instanceof BasicDBObject ? (BasicDBObject) actual
                : BasicDBObject.parse(String.valueOf(actual));
        assertEquals(message, idFirst(BasicDBObject.parse(expected)).toJson(), idFirst(actualDoc).toJson());
    }

    /**
     * The 3.x serializer always wrote a top level _id first, as the server does on insert,
     * regardless of the order it was added to the document.
     */
    private static BasicDBObject idFirst(BasicDBObject doc) {
        if (!doc.containsField("_id")) {
            return doc;
        }
        BasicDBObject result = new BasicDBObject("_id", doc.get("_id"));
        for (String key : doc.keySet()) {
            if (!"_id".equals(key)) {
                result.put(key, doc.get(key));
            }
        }
        return result;
    }
}
