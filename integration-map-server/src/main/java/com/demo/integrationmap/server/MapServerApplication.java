package com.demo.integrationmap.server;

import com.demo.integrationmap.server.cli.Cli;
import com.demo.integrationmap.server.cli.ServiceDescribe;
import com.demo.integrationmap.server.cli.SnapshotExport;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.Arrays;

/**
 * {@code java -jar integration-map-server.jar [--config=…] [--snapshot=…] [--port=…]} runs the map;
 * {@code java -jar integration-map-server.jar export …} saves the services' descriptors to a folder;
 * {@code java -jar integration-map-server.jar describe СЕРВИС.jar…} builds them from jars, without starting the
 * services. See {@link Cli#USAGE}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class MapServerApplication {

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("export")) {
            System.exit(SnapshotExport.run(Arrays.copyOfRange(args, 1, args.length), System.out, System.err));
        }
        if (args.length > 0 && args[0].equals("describe")) {
            System.exit(ServiceDescribe.run(Arrays.copyOfRange(args, 1, args.length), System.out, System.err));
        }
        if (Cli.wantsHelp(args)) {
            Cli.printUsage(System.out);
            return;
        }
        String[] springArgs;
        try {
            springArgs = Cli.serverArgs(args);
        } catch (Cli.UsageException e) {
            System.err.println(e.getMessage());
            System.err.println();
            Cli.printUsage(System.err);
            System.exit(2);
            return;
        }
        SpringApplication.run(MapServerApplication.class, springArgs);
    }
}
