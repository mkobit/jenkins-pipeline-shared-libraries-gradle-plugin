import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition
import org.jenkinsci.plugins.workflow.job.WorkflowJob
import org.junit.Rule
import org.jvnet.hudson.test.JenkinsRule
import spock.lang.Specification
import spock.lang.Unroll

class SandboxedStepSpec extends Specification {

    @Rule
    JenkinsRule jenkins = new JenkinsRule()

    @Unroll
    def "#script logs '#greeting' with sandbox=true"() {
        given:
        def job = jenkins.createProject(WorkflowJob)
        job.setDefinition(new CpsFlowDefinition(script, true))

        when:
        def run = jenkins.buildAndAssertSuccess(job)

        then:
        jenkins.assertLogContains(greeting, run)

        where:
        script                | greeting
        "sayHello()"          | "Hello, world!"
        "sayHello('Jenkins')" | "Hello, Jenkins!"
    }

    def "the sandbox rejects an unsafe call"() {
        given:
        def job = jenkins.createProject(WorkflowJob)
        job.setDefinition(new CpsFlowDefinition("System.exit(1)", true))

        when:
        def run = job.scheduleBuild2(0).get()

        then:
        jenkins.assertLogContains("RejectedAccessException", run)
    }
}
