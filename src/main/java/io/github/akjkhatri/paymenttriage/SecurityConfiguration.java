package io.github.akjkhatri.paymenttriage;

import java.util.List;

import jakarta.servlet.DispatcherType;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/** A simple login for the demo. A real system would use the company's identity provider. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityConfiguration.Users.class)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(requests -> requests
                        // Lets Spring Boot write its error response after a request that was already checked
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/reversals/**").hasRole("APPROVER")
                        .requestMatchers("/api/triage").hasAnyRole("OPERATOR", "APPROVER")
                        .anyRequest().denyAll())
                .httpBasic(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Every POST needs a JSON body, which another website cannot send without permission (CORS)
                .csrf(csrf -> csrf.disable())
                .build();
    }

    @Bean
    UserDetailsService users(Users config) {
        List<UserDetails> users = config.users().stream()
                .map(user -> User.withUsername(user.name())
                        .password("{noop}" + user.password())
                        .roles(user.role())
                        .build())
                .toList();
        return new InMemoryUserDetailsManager(users);
    }

    @ConfigurationProperties("triage")
    record Users(List<DemoUser> users) {

        record DemoUser(String name, String password, String role) {

            @Override
            public String toString() {
                return name + " (" + role + ")"; // never print the password
            }
        }
    }
}
