package io.orderflow.runtime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
@Configuration
public class SecurityConfiguration {
    @Bean UserDetailsService users(@Value("${orderflow.auth.alice-password}") String alice,@Value("${orderflow.auth.bob-password}") String bob,@Value("${orderflow.auth.ops-password}") String ops) {
        if (alice.length()<12 || bob.length()<12 || ops.length()<12 || alice.equals(bob) || alice.equals(ops) || bob.equals(ops)) throw new IllegalArgumentException("Use distinct local test passwords of at least 12 characters");
        var enc=new BCryptPasswordEncoder();
        return new InMemoryUserDetailsManager(User.withUsername("alice").password(enc.encode(alice)).roles("CUSTOMER").build(),User.withUsername("bob").password(enc.encode(bob)).roles("CUSTOMER").build(),User.withUsername("ops").password(enc.encode(ops)).roles("OPS").build());
    }
    @Bean org.springframework.security.crypto.password.PasswordEncoder passwordEncoder(){ return new BCryptPasswordEncoder(); }
    @Bean SecurityFilterChain chain(HttpSecurity http) throws Exception {
        return http.csrf(csrf->csrf.disable()) // Local stateless API, not a browser application.
            .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a->a.dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll().requestMatchers("/actuator/health","/actuator/prometheus").permitAll()
                .requestMatchers("/internal/recovery","/internal/recovery/**").hasRole("OPS")
                .requestMatchers("/orders","/orders/**").hasRole("CUSTOMER")
                .requestMatchers("/inventory","/inventory/**").hasAnyRole("CUSTOMER","OPS")
                .anyRequest().hasRole("OPS"))
            .httpBasic(Customizer.withDefaults()).build();
    }
}
