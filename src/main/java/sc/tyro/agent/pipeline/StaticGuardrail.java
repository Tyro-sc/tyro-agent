package sc.tyro.agent.pipeline;

import org.springframework.stereotype.Service;
import sc.tyro.agent.model.GeneratedTestSuite;

import java.util.ArrayList;
import java.util.List;

@Service
public class StaticGuardrail {

    private static final List<String> FORBIDDEN_TOKENS = List.of(
            "org.openqa.selenium",
            "By.xpath(",
            "By.cssSelector(",
            "driver.findElement("
    );

    public List<String> validate(GeneratedTestSuite suite) {
        List<String> violations = new ArrayList<>();
        if (suite == null || suite.files() == null || suite.files().isEmpty()) {
            violations.add("GeneratedTestSuite contains no generated files.");
            return List.copyOf(violations);
        }

        for (GeneratedTestSuite.GeneratedFile file : suite.files()) {
            String path = file.relativePath() == null ? "" : file.relativePath();
            String content = file.content() == null ? "" : file.content();

            if (!path.endsWith(".groovy")) {
                violations.add("File '" + path + "' must have a .groovy extension.");
            }
            for (String token : FORBIDDEN_TOKENS) {
                if (content.contains(token)) {
                    violations.add("File '" + path + "' contains forbidden Selenium/WebDriver usage: " + token);
                }
            }
            if (path.endsWith("Test.groovy") && !content.contains("sc.tyro.core.Tyro")) {
                violations.add("Test file '" + path + "' is missing sc.tyro.core.Tyro import.");
            }
        }
        return List.copyOf(violations);
    }
}
