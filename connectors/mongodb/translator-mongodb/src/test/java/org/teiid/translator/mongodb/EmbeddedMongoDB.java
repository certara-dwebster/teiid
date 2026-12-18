package org.teiid.translator.mongodb;

import de.flapdoodle.embed.mongo.MongodExecutable;
import de.flapdoodle.embed.mongo.MongodProcess;
import de.flapdoodle.embed.mongo.MongodStarter;
import de.flapdoodle.embed.mongo.config.MongodConfig;
import de.flapdoodle.embed.mongo.config.Net;
import de.flapdoodle.embed.mongo.distribution.Version;
import de.flapdoodle.embed.process.runtime.Network;

public class EmbeddedMongoDB {
    private static final MongodStarter starter = MongodStarter.getDefaultInstance();
    private MongodExecutable _mongodExe;
    private MongodProcess _mongod;

    public EmbeddedMongoDB() throws Exception {
        //the 4.x+ java driver requires a MongoDB server of at least 4.2
        _mongodExe = starter.prepare(MongodConfig.builder()
        .version(Version.Main.V4_4)
        .net(new Net(12345, Network.localhostIsIPv6()))
        .build());
        _mongod = _mongodExe.start();
    }

    public void stop() {
        _mongod.stop();
        _mongodExe.stop();
    }
}
