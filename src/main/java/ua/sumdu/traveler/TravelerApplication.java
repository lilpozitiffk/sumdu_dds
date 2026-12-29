package ua.sumdu.traveler;

import java.util.Arrays;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import ua.sumdu.traveler.cli.ApplySqlTool;
import ua.sumdu.traveler.cli.RebalanceTool;
import ua.sumdu.traveler.cli.RebuildProjectionsTool;

@SpringBootApplication
@EnableScheduling
public class TravelerApplication {

    public static void main(String[] args) {
        if (args.length > 0 && ApplySqlTool.COMMAND.equals(args[0])) {
            System.exit(new ApplySqlTool(System.out, System.err).run(Arrays.copyOfRange(args, 1, args.length)));
        }
        if (args.length > 0 && RebuildProjectionsTool.COMMAND.equals(args[0])) {
            System.exit(new RebuildProjectionsTool(System.out, System.err).run(Arrays.copyOfRange(args, 1, args.length)));
        }
        if (args.length > 0 && RebalanceTool.COMMAND.equals(args[0])) {
            System.exit(new RebalanceTool(System.out, System.err).run(Arrays.copyOfRange(args, 1, args.length)));
        }
        SpringApplication.run(TravelerApplication.class, args);
    }
}
