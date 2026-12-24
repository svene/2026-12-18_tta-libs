# tta-libs

Libraries for projects made by the tta Scaffolder, published to Maven Central under `io.github.svene`. Every module
has the same version.

| Module                     | What it holds                                                                                   |
|----------------------------|-------------------------------------------------------------------------------------------------|
| `tta-validation`           | `@DomainValue`, `@TextForm`, `ConstructorValidation`, `FieldViolation`, `MessageCode`: "parse, don't validate" |
| `tta-validation-processor` | The annotation processor that generates `ParsedXxx` and `XxxConstraints` for a `@DomainValue`   |
| `tta-http`                 | RFC 9457 problem details: `ProblemDetail`, `ProblemResponse`, `ProblemType`                     |
| `tta-i18n`                 | Build-time generators for Message catalogs: validation messages as MessageFormat 2, code types for TypeScript and Java |
| `tta-i18n-runtime`         | The texts of the Message catalogs in Java, for templates that run on the server                 |
| `tta-fanout`               | Server push with several replicas: the interface `Fanout`, and the in-process default for one replica |
| `tta-fanout-postgres`      | The `Fanout` across replicas, with Postgres `LISTEN`/`NOTIFY`                                   |

Java 25 or later. Every jar carries a Jandex index, so Quarkus finds its classes without extra configuration.

## Setup (Maven)

```xml
<properties>
  <tta-libs.version>0.8.0</tta-libs.version>
</properties>

<dependencies>
  <dependency>
    <groupId>io.github.svene</groupId>
    <artifactId>tta-validation</artifactId>
    <version>${tta-libs.version}</version>
  </dependency>
  <!-- HTTP modules only -->
  <dependency>
    <groupId>io.github.svene</groupId>
    <artifactId>tta-http</artifactId>
    <version>${tta-libs.version}</version>
  </dependency>
</dependencies>
```

The processor is never a dependency: name it in `annotationProcessorPaths`. Do this in the parent's
`pluginManagement`, so it applies to every module. Quarkus dev mode reads the processor paths only from the module
that runs `quarkus:dev`, such as `app-server` (quarkus#10833), and JDK 23+ runs no processor that it finds on the
class path.

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <parameters>true</parameters>
    <annotationProcessorPaths>
      <path>
        <groupId>io.github.svene</groupId>
        <artifactId>tta-validation-processor</artifactId>
        <version>${tta-libs.version}</version>
      </path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

Hibernate Validator must be on the runtime class path, e.g. through `quarkus-hibernate-validator`. `tta-validation`
declares it and `jakarta.validation-api` with scope `provided`.

## Domain values

```java
@DomainValue
public record Reservation(@NotBlank String name, @Positive int persons) implements ParsedReservation {

    public Reservation {
        ReservationConstraints.requireValid(name, persons);
    }

    @TextForm
    private Reservation(@NotBlank String name,
            @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String persons) {
        this(name, Integer.parseInt(persons.trim()));
    }

    public static ParsedReservation parse(String name, int persons) {
        return ReservationConstraints.parse(name, persons);
    }

    public static ParsedReservation parse(String name, String persons) {
        return ReservationConstraints.parse(name, persons);
    }
}
```

The processor generates, next to the record:

- `ParsedReservation`, with the same visibility as the record:
  `sealed interface ParsedReservation permits Reservation, ParsedReservation.Invalid`. `Invalid` holds every
  violation, unmodifiable. A `switch` over a `parse` result is exhaustive.
- `ReservationConstraints`, package-private. Its methods:
  - `requireValid(...)`: for trusted data. Throws `IllegalArgumentException` with every violation, e.g.
    `name: must not be blank; persons: must be greater than 0`.
  - `validate(...)`
  - `parse(...)`: typed, with no `Object...`.
  - With a `@TextForm`, also `validateText(...)` and `parse(String...)`. These check the text form's constraints,
    convert each value, then apply the record's own constraints.

The records keep their one-line `parse` delegates, so callers and the IDE see a plain static method.

`FieldViolation.of(invalid.violations())` turns violations into paths and messages, sorted, for any boundary.

### Message codes

A `FieldViolation` also has the message as data, so a UI can write it in the user's language:

- `code`: the validation library's own message key without braces, e.g. `jakarta.validation.constraints.Max.message`.
  It is null for a message written out in the annotation, such as `"must be a number"`. To give such a message a code,
  use a key of your own, `"{shop.Number.message}"`, with its English text in `ValidationMessages.properties`.
- `params`: the constraint's attributes, without `message`, `groups` and `payload`, e.g. `value: 2000`. Two more are not
  attributes: `validatedValue`, the rejected value, for `LuhnCheck`, `Mod10Check` and `Mod11Check`; and `duration`,
  ISO 8601, for `DurationMin` and `DurationMax`.

Parameters are typed and never formatted: numbers, booleans, strings and lists of these. An enum constant is its name.
A value that is text in the annotation, such as `@DecimalMax("9.50")`, stays text.

`MessageCode.of(constraintDescriptor)` gives the same code and parameters without a violation, e.g. for a form's view
model, with the descriptors from `ConstructorValidation.describe(constructor)`. It has no `validatedValue`, as only a
violation has one.

`toString()` leaves out the code and the parameters, so log lines stay short.

The message itself is always English, whatever the JVM's default locale or a request's `Accept-Language`. It is read only
from the bundles without a language suffix, so your own `ValidationMessages.properties` must hold the English texts.
`ValidationMessages_en.properties` is not needed, and not read here. A custom `MessageInterpolator` is not used either.

### Compile-time checks

Each check below is a compile error on the line at fault, and only that one. The processor still writes the files
it can, so no "cannot find symbol ParsedXxx" errors follow.

- `@DomainValue` goes on a top-level, non-generic record that implements its `ParsedXxx`.
- `@TextForm` goes on a constructor of such a record, at most one per record.
- The `@TextForm` takes one `String` per component, in the same order and with the same names.
- Every component type has a text conversion:

| Type                                                     | Conversion                                    |
|----------------------------------------------------------|-----------------------------------------------|
| `String`                                                 | as is (not trimmed)                           |
| `int`, `long`, `Integer`, `Long`                         | `parseInt` / `parseLong` of the trimmed text  |
| `boolean`, `Boolean`                                     | `Boolean.parseBoolean` of the trimmed text    |
| `BigDecimal`                                             | `new BigDecimal` of the trimmed text          |
| `LocalDate`, `LocalDateTime`                             | ISO `parse` of the trimmed text               |
| an enum                                                  | `valueOf` of the trimmed text                 |
| any other type with a static `parse` or `valueOf` method | that method, with the trimmed text             |

For the last row, the method takes a `String` or a `CharSequence`, returns the type, and the generated class must
be able to call it: public, or non-private in the same package. A `parse` method wins over `valueOf`. For every
type except `String` and primitives, blank text becomes `null`.

The `@TextForm`'s constraints decide what may be converted: they must rule out every text that the conversion would
reject. Text that passes them but fails to convert is a bug in the constraints, and `parse` throws. For a primitive
component this includes `@NotNull` or `@NotBlank` on its text.

### Stale generated code

`XxxConstraints` holds the record's component names and types as they were when it was generated, and checks them
against the record when its class loads. If you rename or reorder components and the processor does not run again
(e.g. an IDE build without annotation processing), the first use fails with an error that names the fix:

```
io.github.svene.tta.validation.StaleGeneratedCodeError: ReservationConstraints was generated for
Reservation(String name, int persons), but the record is now Reservation(String guest, int persons). The generated
code is stale: rebuild with Maven (e.g. mvn compile), restart Quarkus dev mode, or rebuild the project in the IDE,
so that tta-validation-processor runs again.
```

A change of a component's type usually shows up first as a `NoSuchMethodError` in the record's own delegates: the
fix is the same.

### Limitations

- **Constraints on type arguments are not checked** (`List<@NotNull String> items`). javac writes a type-use
  annotation on a record component's type argument to the canonical constructor with the target of a field, not of a
  parameter, so Bean Validation does not see it when it validates the constructor's parameters. Put such constraints
  on the component itself (`@NotEmpty`), or check the elements in a domain value of their own.
- The `Validator` of a record is built lazily, on first use, never in a static initializer, so a native image can be built
  (HV000064).

## Problem details (`tta-http`)

`ProblemResponse` builds every error response of a JSON API: `invalidInput(log, event, violations)` for a 400,
`of(log, event, type, extensions)` for one of your own types, `aboutBlank(status)` for errors whose status says it
all. Type URIs are relative to the configuration property `problem.base-uri`.

`ProblemType` is an interface. The library provides `ProblemType.INVALID_INPUT`. A project keeps its own
Business-rule problems in an enum:

```java
public enum ShopProblem implements ProblemType {
    TABLE_NOT_OCCUPIED;

    public int status() { return 409; }
    public URI uri(String base) { return ProblemType.uri(base, "table-not-occupied"); }
    public String title() { return "Table not occupied"; }
}
```

Each entry of an invalid input's `errors` has the violation's Message code and parameters next to the English `detail`.
Without a code, both members are left out:

```json
{
  "detail": "must be less than or equal to 2000",
  "pointer": "#/persons",
  "code": "jakarta.validation.constraints.Max.message",
  "params": { "value": 2000 }
}
```

`ProblemDetail` and its `Error` carry `@RegisterForReflection`, so Jackson can write them in a native image.
`tta-http` expects Quarkus REST with Jackson, MicroProfile Config and JBoss Logging on the class path; it declares
them as `provided`.

## Message catalogs (`tta-i18n`)

Three generators that a project's build runs with `exec-maven-plugin`. The jar is a dependency of the plugin, not of the
project, and has no dependencies of its own.

```xml
<plugin>
  <groupId>org.codehaus.mojo</groupId>
  <artifactId>exec-maven-plugin</artifactId>
  <dependencies>
    <dependency>
      <groupId>io.github.svene</groupId>
      <artifactId>tta-i18n</artifactId>
      <version>${tta-libs.version}</version>
    </dependency>
  </dependencies>
  <executions>
    <execution>
      <id>validation-messages</id>
      <phase>process-classes</phase>
      <goals><goal>java</goal></goals>
      <configuration>
        <includePluginDependencies>true</includePluginDependencies>
        <mainClass>io.github.svene.tta.i18n.ValidationMessagesWriter</mainClass>
        <arguments>
          <argument>${project.basedir}/src/main/messages</argument>
          <argument>${project.build.directory}/i18n</argument>
        </arguments>
      </configuration>
    </execution>
    <execution>
      <id>message-codes</id>
      <phase>process-classes</phase>
      <goals><goal>java</goal></goals>
      <configuration>
        <includePluginDependencies>true</includePluginDependencies>
        <mainClass>io.github.svene.tta.i18n.MessageCodesWriter</mainClass>
        <arguments>
          <argument>${project.basedir}/src/main/messages/en.json</argument>
          <argument>${project.basedir}/generated/types/message-codes.ts</argument>
        </arguments>
      </configuration>
    </execution>
  </executions>
</plugin>
```

A message file, `src/main/messages/<tag>.json`, is one flat JSON object: Message code to message, in MessageFormat 2.
`<tag>` is a BCP 47 language tag, such as `de` or `pt-BR`.

### Validation messages

`ValidationMessagesWriter` writes `<tag>.json` for every language that Hibernate Validator ships. It reads Hibernate
Validator's bundles and the project's own `ValidationMessages*.properties` from the class path of the module it runs
in, so that module needs Hibernate Validator there. The project's entries win. The Message code is the bundle's key,
unchanged: `jakarta.validation.constraints.Size.message`.

- English is the root bundle plus `_en`. Every other language keeps its gaps: German lacks 3 of the 49
  messages, Brazilian Portuguese 45.
- The project's message files are not merged into the output. They only tell which languages the project offers and
  which messages it overrides.
- `BitcoinAddress` is left out: the validator puts its message together from several keys, so it has no single code.

Some of the messages use the Expression Language (EL), which no browser evaluates. The jar has a hand-written message
for each of those, per language. They take these parameters:

| Constraint                               | Parameters                                                                              |
|------------------------------------------|-----------------------------------------------------------------------------------------|
| `DecimalMin`, `DecimalMax`               | `value`, `inclusive`                                                                    |
| `DurationMin`, `DurationMax`             | `inclusive`, `duration`: ISO 8601, formatted by the custom function `:duration`         |
| `LuhnCheck`, `Mod10Check`, `Mod11Check`  | `validatedValue`                                                                        |

They also correct mistakes in Hibernate Validator's texts: English words in Hungarian and Chinese, reversed letters in
Arabic, "or equal" for an exclusive bound in Korean.

A message that the jar can't translate is never written with its EL. This happens if a new version of Hibernate
Validator changes a text, or if the project's own properties use EL. What follows depends on the language:

- **The project offers it**: the build fails and names each message. To fix it, write the message in that language's
  message file. A project offers English, and every language that it has a message file for. A file for a region,
  `pt-BR.json`, counts for its base language `pt` too.
- **The project doesn't offer it**: the message is left out of that language's output, with a warning. Today these are
  `Min` and `Max` in Azerbaijani.

### Message codes

`MessageCodesWriter` writes the codes of `en.json`, each with the parameters its message takes, so `tsc` finds an unknown
code and a missing or extra parameter:

```ts
export type MessageParams = {
	"orders.title": {};
	"orders.total": { name: string | number; total: number; day: string };
};

export type MessageCode = keyof MessageParams;
```

```ts
declare function t<C extends MessageCode>(code: C, ...params: {} extends MessageParams[C] ? [] : [MessageParams[C]]): string;
```

A parameter's type comes from its function in the message: `:number` and `:integer` give `number`; `:datetime`, `:date`,
`:time` and `:duration` give `string` (ISO 8601); anything else gives `string | number`. Parameters in `.input`, `.match`
and options count too. Invalid MessageFormat 2 fails the build and names the file and the code.

### Message codes in Java

For templates that run on the server, `JavaMessagesWriter` writes `Msg.java`: a method per code of `en.json`, and for each
parameter name a type and a factory. The class needs `tta-i18n-runtime`, below.

```java
Msg.ordersTitle()
Msg.orderLine(Msg.item(line.item()), Msg.quantity(line.quantity()))   // {$quantity :integer}× {$item}
```

`javac` refuses an unknown code, and a missing, extra or swapped parameter, also if both have the same type. It can't see
that a parameter gets the wrong value, as in `Msg.quantity(line.table())`.

- The parameters are in alphabetical order, so rewording a message changes no call.
- `:number` and `:integer` take a `Number`; `:time` and `:duration` a `String` (ISO 8601); anything else takes either.
- A name that Java needs itself gets a `_`: `Msg.class_(...)`.
- A code that is a URI, the type of a problem, gets no method.

```xml
<execution>
  <id>java-messages</id>
  <phase>generate-sources</phase>
  <goals><goal>java</goal></goals>
  <configuration>
    <includePluginDependencies>true</includePluginDependencies>
    <mainClass>io.github.svene.tta.i18n.JavaMessagesWriter</mainClass>
    <sourceRoot>${project.build.directory}/generated-sources/messages</sourceRoot>
    <arguments>
      <!-- the message files, and the output of ValidationMessagesWriter -->
      <argument>${project.basedir}/src/main/resources/messages</argument>
      <argument>${project.build.directory}/generated-resources/validation-messages</argument>
      <!-- where to look for the codes in use -->
      <argument>${project.basedir}/..</argument>
      <argument>org.acme.shop.generated</argument>
      <argument>${project.build.directory}/generated-sources/messages</argument>
    </arguments>
  </configuration>
</execution>
```

`ValidationMessagesWriter` must run before it, so it goes into `generate-sources` too, as an earlier execution.

The build fails, and names each message, for a function or an option that `tta-i18n-runtime` lacks, for a translation with
a parameter that the English message doesn't have, and for a translation of an unknown code. It warns about codes that a
language lacks, and about codes that no source uses.

## Texts at run time (`tta-i18n-runtime`)

An ordinary dependency of the module with the templates. It brings ICU4J, 15 MB, which a project with its templates in
TypeScript doesn't need. It expects JBoss Logging on the class path.

```java
UserLanguage language = Msg.LANGUAGES.choose(langCookie, acceptLanguageHeader);   // both may be null
String html = Texts.in(language, () -> page.render(vm));
```

Inside `Texts.in`, `Msg` and these give plain text, never HTML, in the User's language. Outside they throw.

| Call                                            | Gives                                                                      |
|-------------------------------------------------|----------------------------------------------------------------------------|
| `Texts.translate(code, params, english)`        | The text of a code that comes as data; without a message, `english`        |
| `Texts.formatNumber`, `formatDate`, `formatTime` | `1,234`; an ISO 8601 instant as a date or a time, in the server's time zone |
| `Texts.shownLanguage()`                         | The tag for `<html lang>`                                                  |
| `ProblemTexts.withTexts(problem)`               | A copy of problem details, as a `Map`, with a `text` for the problem and for each violation |

- **Languages**: the first offered one of the cookie and the browser's languages, else English. Numbers and dates take the
  region of the browser's language: `de-CH` for `de`.
- **Message catalogs** come from the class path: `messages/<tag>.json` of the project, then
  `validation-messages/<tag>.json`, then English. A region, `pt-BR`, adds to `pt`.
- **Functions**: `:integer`, `:number`, `:string`, `:time` with `precision`, and `:duration` with `style`. A value that is
  missing or doesn't fit gives `{$name}` and a warning in the log, never an exception.
- **The texts are those of the TypeScript library** `messageformat`. `TranslatorTest` compares 14,272 recorded ones. ICU4J's
  MessageFormat 2 is a technology preview, so run it after every update of ICU4J.
- **A native image** needs no configuration: the jar names the locale data that ICU4J needs.

## Fan-out across replicas (`tta-fanout`, `tta-fanout-postgres`)

With several replicas, a page is connected to one of them, and the change it should hear of may happen in another.
`Fanout` carries a message to every replica, the sending one included:

```java
@Inject Fanout fanout;

void start(@Observes StartupEvent event) {
    fanout.listen(message -> writeToOwnStreams(message), () -> writeToOwnStreams(CHANNEL_OPENED));
}

void broadcast(String message) {
    fanout.send(message);      // after the state is committed, and not on an event loop
}
```

A message is a hint that something changed, never the content: one can be lost. The second argument of `listen` is called
each time that may have happened, after every (re)connect, so the pages read the current state again.

The module that pushes depends on `tta-fanout`, which brings no transport. Its default bean serves one replica. For
several, the module that assembles the application, such as `app-server`, adds the other one, whose bean replaces the
default:

```xml
<dependency>
  <groupId>io.github.svene</groupId>
  <artifactId>tta-fanout-postgres</artifactId>
  <version>${tta-libs.version}</version>
  <scope>runtime</scope>
</dependency>
```

It uses the project's `quarkus-jdbc-postgresql` and its datasource, and holds one more connection per replica, outside the
pool, to listen on.

| Property                          | Default                 | Meaning                                                              |
|-----------------------------------|-------------------------|----------------------------------------------------------------------|
| `tta.fanout.postgres.datasource`  | the default datasource  | The name of the datasource to use; one that does not exist fails the start |
| `tta.fanout.postgres.channel`     | `tta_fanout`            | Applications that share a database need different channels            |
| `tta.fanout.postgres.listen-url`  | the datasource's URL    | The JDBC URL to listen at, with the datasource's credentials         |
| `tta.fanout.postgres.probe-after` | `10s`                   | How long the listen connection may be silent before it is probed     |

- **Failures** break no request and stop no replica. If sending fails, that is logged (`FANOUT_SEND_FAILED`) and only the
  sending replica's listeners get the message. If the listen connection is lost (`FANOUT_LISTEN_LOST`), it is opened again,
  with up to about 10 s between two attempts. Until then the replica gets no messages, its own included.
- **A long message** counts as a failure to send: Postgres refuses 8000 bytes or more.
- **PgBouncer** with transaction pooling: set `listen-url` to Postgres itself. Without it nothing fails and nothing is
  logged, but the messages never arrive. Sending goes through PgBouncer.
- **Failover**: name all servers in the URL, `jdbc:postgresql://a,b/shop?targetServerType=primary`. `LISTEN` does not work
  on a hot standby.
- **Recommended for the datasource**: `quarkus.datasource.jdbc.validate-on-borrow=true`, so that after an outage neither a
  send nor a page's request meets a dead connection; and with `quarkus-smallrye-health`,
  `quarkus.datasource.health-exclude=true`, or every replica is taken out of service while Postgres is down.
- **In a transaction**, `send` takes part in it: the message goes out with the commit, but a refused one breaks the
  transaction. So call it after the commit.

## Building

```
mvn verify
```

The tests of the fan-out need Docker or Podman.

`tta-validation-processor-it` uses the processor the way a project does. `tta-validation-native-it` checks, on a German
JVM, that violation messages are English. `tta-validation-dev-it` checks that validation still works after a live reload in
Quarkus dev mode. `tta-i18n-native-it` generates a `Msg` and compares its texts with the recorded
ones, and in every locale with those of the JVM. `tta-fanout-native-it` sends messages through Postgres on a named
datasource. None of them is ever published.

The modules `*-native-it` in native images, which are built in a container (needs Docker or Podman):

```
mvn verify -Dnative -pl tta-validation,tta-validation-native-it
mvn verify -Dnative -pl tta-i18n-runtime,tta-i18n,tta-i18n-native-it
mvn verify -Dnative -pl tta-fanout,tta-fanout-postgres,tta-fanout-native-it
```

See [RELEASING.md](RELEASING.md) for releases.
