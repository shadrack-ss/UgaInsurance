package ug.ugainsurance;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Fails the build when one module reaches into another's internals (SDD 2.2: modules talk only
 * through each other's public service classes in the module's top package).
 * The shared module is open: every module may use it.
 */
class ModuleStructureTests {

    static final ApplicationModules MODULES = ApplicationModules.of(ApiApplication.class);

    @Test
    void modulesRespectTheirBoundaries() {
        MODULES.verify();
    }
}
