package sc.tyro.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ImportRuntimeHints;
import sc.tyro.agent.config.FactoryRuntimeHints;

@SpringBootApplication
@ImportRuntimeHints(FactoryRuntimeHints.class)
public class TyroAgentApplication {

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(TyroAgentApplication.class, args)));
    }
}
