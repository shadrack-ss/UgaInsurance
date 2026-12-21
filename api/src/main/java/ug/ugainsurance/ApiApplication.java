package ug.ugainsurance;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The UgaInsurance API: one Spring Boot application made of modules, one package each (accounts,
 * applications, audit, claims, complaints, configuration, content, files, learn, notifications,
 * payments, privacy, questions, shared, staff).
 *
 * <p>A modular monolith on purpose (SDD 2.2): one deployable is all a two-week build and one insurer's
 * first year need, and the module boundaries are enforced by {@code ModuleStructureTests}, so a module can
 * be pulled out later without untangling it first. A module's other packages ({@code domain},
 * {@code infrastructure}, {@code web}) are private to it; other modules call only its public service
 * classes in the top package. {@code shared} is open to all.
 */
@SpringBootApplication
public class ApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(ApiApplication.class, args);
	}

}
