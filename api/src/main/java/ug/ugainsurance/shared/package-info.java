/**
 * Building blocks every module may use: the error format, the insurer of the current request,
 * the current actor, and the Idempotency-Key handling. Open module: its sub-packages are public
 * to the other modules.
 */
@ApplicationModule(type = ApplicationModule.Type.OPEN)
package ug.ugainsurance.shared;

import org.springframework.modulith.ApplicationModule;
