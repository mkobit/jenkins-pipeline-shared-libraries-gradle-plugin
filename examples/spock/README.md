## Spock example

Demonstrates Spock as the integration-test framework for a Jenkins shared library, exercised against a real Jenkins instance via `JenkinsRule`.

| Suite | Spock | Sandbox |
|---|---|---|
| `integrationTest` | 2.x, Groovy 3.0, JUnit Platform | `sandbox=false` only |
| `sandboxIntegrationTest` | 1.3, Groovy 2.4, JUnit 4 | `sandbox=true` and `sandbox=false` |

### Select a Spock version

Jenkins runs Groovy 2.4.21, and Spock 2.x brings Groovy 3 onto the test classpath.
With both versions present, a `sandbox=true` pipeline fails with "Cannot reference 'toArray' before supertype constructor has been called" (issue #159).

- To test with the sandbox, use Spock 1.3 for Groovy 2.4. It is an old release and has only JUnit 4 support, but it runs on the same Groovy version as Jenkins.
- To use Spock 2.x features, set `sandbox=false`.

`SandboxLimitationPinSpec` pins the Spock 2.x failure.
If that spec starts to fail, the conflict is gone, and `integrationTest` can use `sandbox=true`.
