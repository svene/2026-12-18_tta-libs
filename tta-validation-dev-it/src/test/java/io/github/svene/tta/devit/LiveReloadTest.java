package io.github.svene.tta.devit;

import io.quarkus.bootstrap.BootstrapAppModelFactory;
import io.quarkus.bootstrap.BootstrapConstants;
import io.quarkus.bootstrap.BootstrapException;
import io.quarkus.bootstrap.app.ApplicationModelSerializer;
import io.quarkus.bootstrap.model.ApplicationModelBuilder;
import io.quarkus.test.QuarkusDevModeTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A live reload loads the application's classes anew, but not those of tta-validation: what it keeps between two calls
 * must not outlive the application's records (#11).
 */
class LiveReloadTest {

	static {
		loadLibraryAsAProjectDoes();
	}

	@RegisterExtension
	static final QuarkusDevModeTest APP = new QuarkusDevModeTest()
		.withApplicationRoot(jar -> jar.addClasses(Table.class, TableResource.class));

	@Test
	void validatesAfterEachLiveReload() throws Exception {
		assertValidates();
		for (int version = 2; version <= 3; version++) {
			String before = "version " + (version - 1);
			String after = "version " + version;
			APP.modifySourceFile(TableResource.class, source -> source.replace(before, after));
			assertThat(get("version")).isEqualTo(after);
			assertValidates();
		}
	}

	/**
	 * Dev mode also reloads tta-validation as long as it is a module of the same workspace, and then this test would pass
	 * whatever the library keeps. So it hands Quarkus an application model that names no reloadable modules, as for a jar
	 * from a repository.
	 */
	private static void loadLibraryAsAProjectDoes() {
		try {
			var model = BootstrapAppModelFactory.newInstance()
				.setTest(true)
				.setDevMode(true)
				.setProjectRoot(Path.of("").toAbsolutePath())
				.resolveAppModel()
				.getApplicationModel()
				.asMap();
			assertThat(model.remove(BootstrapConstants.MAPPABLE_LOCAL_PROJECTS)).as("reloadable modules").isNotNull();
			// JVM options for launching dev mode, not needed here: Quarkus fails to write them a second time if there are none
			model.remove(BootstrapConstants.MAPPABLE_EXTENSION_DEV_CONFIG);
			Path file = Path.of("target", "app-model-without-reloadable-modules").toAbsolutePath();
			ApplicationModelSerializer.serialize(ApplicationModelBuilder.fromMap(model), file);
			System.setProperty(BootstrapConstants.SERIALIZED_TEST_APP_MODEL, file.toString());
		} catch (BootstrapException | IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void assertValidates() throws Exception {
		assertThat(get("violations")).isEqualTo("[name]: must not be blank; [seats]: must be less than or equal to 2");
		assertThat(get("constrained")).isEqualTo("name, seats");
	}

	private static String get(String path) throws IOException, InterruptedException {
		try (HttpClient client = HttpClient.newHttpClient()) {
			var request = HttpRequest.newBuilder(URI.create("http://localhost:8080/" + path)).build();
			return client.send(request, BodyHandlers.ofString()).body();
		}
	}
}
