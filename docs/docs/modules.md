# Modules

Phileas is published as several Maven artifacts under the `ai.philterd` group. All of them share one version.

| Artifact | Use it for | Brings in |
|---|---|---|
| `phileas` | Text and PDF redaction. This is the default choice. | `phileas-core` and `phileas-pdf`. It holds no code of its own. |
| `phileas-core` | Text redaction only. | The redaction engine, with no PDFBox. |
| `phileas-pdf` | PDF redaction. | `phileas-core` and PDFBox. |
| `phileas-ooxml` | [Word and Excel redaction](word_and_excel.md). | `phileas-core` and the Apache POI package layer. |
| `phileas-rtf` | [RTF redaction](rtf.md). | `phileas-core` only. |
| `phileas-email` | [Email redaction](email.md) (`.eml` and Outlook `.msg`). | `phileas-pdf`, `phileas-ooxml`, `phileas-rtf`, Jakarta Mail (Eclipse Angus), and Apache POI's HSMF. |
| `phileas-pheye-onnx` | [Local PhEye inference](local_inference/index.md), added alongside `phileas` or `phileas-core`. | ONNX Runtime and the DJL tokenizers. |

`phileas` does not include `phileas-ooxml`, which adds Apache POI, so an application that redacts Word and Excel documents depends on it as well, with the same version. The same holds for `phileas-rtf` and `phileas-email`. `phileas` also does not include `phileas-pheye-onnx`, so the ONNX Runtime and tokenizer native libraries reach an application only if it asks for them. `phileas-pheye-onnx` declares `phileas-core` with `provided` scope, so the application must depend on `phileas` or `phileas-core` itself. Use the same version for all of them.

`phileas-parent` is the parent POM of the others. Applications do not depend on it.

`PdfFilterService` is in `phileas-pdf`, `OoxmlFilterService` in `phileas-ooxml`, `RtfFilterService` in `phileas-rtf`, and `EmailFilterService` in `phileas-email`, in the package `ai.philterd.phileas.services.filters.filtering`, which `phileas-core` also uses. This has no effect on the classpath, but these jars cannot be used together on the Java module path.

## Builds that do not resolve transitive dependencies

A build that resolves transitive dependencies, which is what Maven and Gradle do by default, gets every jar Phileas uses: each dependency brings its own dependencies with it. A build that does not resolve transitive dependencies gets only the jars it names. An OpenSearch plugin is one: OpenSearch's build tools set `transitive = false` on every dependency whose group does not start with `org.opensearch`, so the plugin lists each jar it bundles.

Such a build has to list `phileas-core` and `phileas-pdf` and their runtime dependencies. `ai.philterd:phileas` holds no classes from 4.6.0; it depends on those two modules and nothing else, so a build that lists only `ai.philterd:phileas` gets no Phileas classes. A build that also redacts Word and Excel documents, RTF documents, or emails, or that runs PhEye inference locally, lists `phileas-ooxml`, `phileas-rtf`, `phileas-email`, or `phileas-pheye-onnx` with its runtime dependencies as well. `phileas-pheye-onnx` declares `phileas-core` with `provided` scope, so it does not bring `phileas-core` into the list; name `phileas-core` as well, or `phileas-pdf`, which depends on it.

To produce the list for a release from its published POMs, rather than copying it by hand, put the modules the build uses in a POM of their own, with that release's version:

```xml
<dependencies>
    <dependency>
        <groupId>ai.philterd</groupId>
        <artifactId>phileas-core</artifactId>
        <version>4.6.0</version>
    </dependency>
    <dependency>
        <groupId>ai.philterd</groupId>
        <artifactId>phileas-pdf</artifactId>
        <version>4.6.0</version>
    </dependency>
</dependencies>
```

Then run:

```
mvn -B dependency:list -DincludeScope=runtime -DoutputFile=runtime.txt
```

`-DincludeScope=runtime` includes the compile and runtime dependencies and leaves out the test and provided ones, which is the set the build has to list. `-B` runs Maven in batch mode, which keeps Maven 3.9 from writing terminal color codes into `runtime.txt`. After a header line, `The following files have been resolved:`, each line of `runtime.txt` is one jar, indented, as `groupId:artifactId:type:version:scope`, for example `ai.philterd:phileas-core:jar:4.6.0:compile`; a line may end with the artifact's Java module name, which can be ignored. A Gradle build can find the same jars with the `dependencies` task on the `runtimeClasspath` configuration of a project that depends on the same modules and not on the OpenSearch build tools.

Repeat this for each release. The list changes when Phileas changes a dependency or a version, and a build that lists an old set fails when Phileas reaches a class in a library it does not have.

Phileas publishes no BOM and no shaded jar for this. A BOM does not remove the list, since a build that does not resolve transitive dependencies still has to name each jar, and a shaded jar would add a second release artifact, carry the licenses of every library it bundles, bundle copies of libraries that an application or a host such as OpenSearch already ships, and hide its dependencies from vulnerability scanners.

## Moving from phileas-pheye-onnx 1.x

Through version 1.1.0, `phileas-pheye-onnx` was versioned separately, in its own repository, and each release targeted one Phileas version. It now has the same version as Phileas, starting at 4.6.0. The coordinate does not change, and there is no version between 1.1.0 and 4.6.0.

To upgrade, set `phileas-pheye-onnx` to the version of `phileas` you use:

```xml
<dependency>
    <groupId>ai.philterd</groupId>
    <artifactId>phileas</artifactId>
    <version>4.6.0</version>
</dependency>
<dependency>
    <groupId>ai.philterd</groupId>
    <artifactId>phileas-pheye-onnx</artifactId>
    <version>4.6.0</version>
</dependency>
```
