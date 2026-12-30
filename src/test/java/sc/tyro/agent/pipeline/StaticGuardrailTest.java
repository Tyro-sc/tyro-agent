package sc.tyro.agent.pipeline;

import org.junit.jupiter.api.Test;
import sc.tyro.agent.model.GeneratedTestSuite;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StaticGuardrailTest {

    private final StaticGuardrail guardrail = new StaticGuardrail();

    @Test
    void acceptsCleanTyroGroovyTestSuite() {
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile(
                        "LoginPageTest.groovy",
                        """
                        package sc.tyro.generated
                        import static sc.tyro.core.Tyro.*
                        class LoginPageTest {
                            void test() { heading('Login').should { be visible } }
                        }
                        """
                )),
                List.of(),
                List.of()
        );

        assertThat(guardrail.validate(suite)).isEmpty();
    }

    @Test
    void rejectsSeleniumAndWebDriverLeaks() {
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile(
                        "LoginPageTest.groovy",
                        """
                        package sc.tyro.generated
                        import org.openqa.selenium.By
                        import static sc.tyro.core.Tyro.*
                        class LoginPageTest {
                            void test() { driver.findElement(By.xpath("//button")) }
                        }
                        """
                )),
                List.of(),
                List.of()
        );

        List<String> violations = guardrail.validate(suite);
        assertThat(violations).anyMatch(v -> v.contains("org.openqa.selenium"));
        assertThat(violations).anyMatch(v -> v.contains("By.xpath"));
        assertThat(violations).anyMatch(v -> v.contains("driver.findElement"));
    }

    @Test
    void rejectsTestFileMissingTyroImport() {
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile(
                        "LoginPageTest.groovy",
                        "package sc.tyro.generated\nclass LoginPageTest {}"
                )),
                List.of(),
                List.of()
        );

        assertThat(guardrail.validate(suite))
                .anyMatch(v -> v.contains("sc.tyro.core.Tyro"));
    }

    @Test
    void rejectsEmptyFilesListAndNonGroovyFilenames() {
        var emptySuite = new GeneratedTestSuite(List.of(), List.of(), List.of());
        assertThat(guardrail.validate(emptySuite)).anyMatch(v -> v.contains("no generated files"));

        var javaFileSuite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("LoginPageTest.java", "class LoginPageTest {}")),
                List.of(),
                List.of()
        );
        assertThat(guardrail.validate(javaFileSuite)).anyMatch(v -> v.contains(".groovy"));
    }

    @Test
    void rejectsGroovyParenlessFindElementAndFindElementsCalls() {
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile(
                        "LoginPageTest.groovy",
                        """
                        package sc.tyro.generated
                        import static sc.tyro.core.Tyro.*
                        class LoginPageTest {
                            void test() {
                                driver.findElement locator
                                driver.findElements (By.cssSelector '.btn')
                            }
                        }
                        """
                )),
                List.of(),
                List.of()
        );

        List<String> violations = guardrail.validate(suite);
        assertThat(violations).anyMatch(v -> v.contains("findElement"));
        assertThat(violations).anyMatch(v -> v.contains("By.cssSelector"));
    }
}
