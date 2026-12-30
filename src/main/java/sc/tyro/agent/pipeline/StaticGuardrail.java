package sc.tyro.agent.pipeline;

import org.springframework.stereotype.Service;
import sc.tyro.agent.model.GeneratedTestSuite;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class StaticGuardrail {

    private record ForbiddenRule(String label, Pattern pattern) {
    }

    private static final List<ForbiddenRule> FORBIDDEN_RULES = List.of(
            new ForbiddenRule("org.openqa.selenium", Pattern.compile("\\borg\\.openqa\\.selenium\\b")),
            new ForbiddenRule("By.xpath", Pattern.compile("\\bBy\\.xpath\\b")),
            new ForbiddenRule("By.cssSelector", Pattern.compile("\\bBy\\.cssSelector\\b")),
            new ForbiddenRule("driver.findElement(s)", Pattern.compile("\\bdriver\\.findElements?\\b"))
    );

    public List<String> validate(GeneratedTestSuite suite) {
        List<String> violations = new ArrayList<>();
        if (suite == null || suite.files() == null || suite.files().isEmpty()) {
            violations.add("GeneratedTestSuite contains no generated files.");
            return List.copyOf(violations);
        }

        for (GeneratedTestSuite.GeneratedFile file : suite.files()) {
            if (file == null) {
                violations.add("GeneratedTestSuite contains a null file entry.");
                continue;
            }
            String path = file.relativePath() == null ? "" : file.relativePath();
            String content = file.content() == null ? "" : file.content();

            if (!path.endsWith(".groovy")) {
                violations.add("File '" + path + "' must have a .groovy extension.");
            }
            for (ForbiddenRule rule : FORBIDDEN_RULES) {
                if (rule.pattern().matcher(content).find()) {
                    violations.add("File '" + path + "' contains forbidden Selenium/WebDriver usage: " + rule.label());
                }
            }
            if (path.endsWith("Test.groovy") && !content.contains("sc.tyro.core.Tyro")) {
                violations.add("Test file '" + path + "' is missing sc.tyro.core.Tyro import.");
            }
        }
        return List.copyOf(violations);
    }
}
