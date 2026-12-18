package ug.ugainsurance.shared.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Optional;

@Configuration
class SharedSecurityConfig {

    /** Nobody is signed in until the security setup supplies its own {@link CurrentActor}. */
    @Bean
    @ConditionalOnMissingBean(CurrentActor.class)
    CurrentActor anonymousActor() {
        return Optional::empty;
    }
}
