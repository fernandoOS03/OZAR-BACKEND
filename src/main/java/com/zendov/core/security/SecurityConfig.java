package com.zendov.core.security;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.security.jwt.JwtFilter;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

	@Value("${cors.allowed-origins}")
	private List<String> corsAllowedOrigins;

	@Value("${SWAGGER_ENABLED:false}")
	private boolean swaggerEnabled;

	// ==========================================================
	// Seguridad y Cadena de Filtros
	// ==========================================================
	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtFilter jwtFilter, TenantFilter tenantFilter,
			CorsConfigurationSource corsConfigurationSource) throws Exception {
		http
				.cors(cors -> cors.configurationSource(corsConfigurationSource))
				.csrf(csrf -> csrf.disable())
				.authorizeHttpRequests(auth -> {
					// 1. Despachos asíncronos (SSE) / error, Preflight OPTIONS y Health Check
					auth.dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ASYNC, jakarta.servlet.DispatcherType.ERROR).permitAll();
					auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
					auth.requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll();

					// 2. Swagger condicional según entorno (LEAK-07)
					if (swaggerEnabled) {
						auth.requestMatchers(
								"/swagger-ui.html",
								"/v3/api-docs",
								"/v3/api-docs/**",
								"/swagger-ui/**"
						).permitAll();
					}

					// 3. Autenticación pública acotada (AUTH-02)
					auth.requestMatchers(HttpMethod.POST,
							"/api/v1/auth/login",
							"/api/v1/auth",
							"/api/v1/auth/logout"
					).permitAll();
					auth.requestMatchers(HttpMethod.POST, "/api/v1/scanner/auth").permitAll();

					// 4. Endpoints públicos del sistema
					auth.requestMatchers(HttpMethod.GET, "/api/v1/formularios/campos").permitAll();
					auth.requestMatchers(HttpMethod.POST, "/api/v1/participantes").permitAll();
					auth.requestMatchers(HttpMethod.POST, "/api/v1/usuarios").permitAll();
					auth.requestMatchers(HttpMethod.POST,
							"/api/v1/participantes/viaje/verificar",
							"/api/v1/viajes/verificar",
							"/api/v1/viaje/verificar"
					).permitAll();
					auth.requestMatchers(HttpMethod.PATCH,
							"/api/v1/viajes/{id}",
							"/api/v1/viaje/{id}",
							"/api/v1/participantes/viaje/{id}"
					).permitAll();
					auth.requestMatchers(HttpMethod.GET, "/api/v1/eventos/slug/**").permitAll();
					auth.requestMatchers("/api/v1/catalogos/**").permitAll();

					// 5. Migraciones de infraestructura (AUTH-08, TENANT-04)
					// Retirado del servicio HTTP público anónimo. Queda bajo /api/v1/admin/** (SCOPE_USER + clave interna)
					// o ejecutable como Job / pipeline CLI.

					// 6. Rutas autorizadas para Staff Scanner (SCOPE_STAFF y SCOPE_USER)
					auth.requestMatchers(HttpMethod.POST, "/api/v1/scanner/escaneos/**").hasAnyAuthority("SCOPE_STAFF", "SCOPE_USER");
					auth.requestMatchers("/api/v1/scanner/sync/**", "/sync/**").hasAnyAuthority("SCOPE_STAFF", "SCOPE_USER");

					// 7. Rutas restringidas exclusivamente para Usuarios de plataforma (SCOPE_USER)
					// Tokens STAFF intentando acceder aquí reciben 403 Forbidden
					auth.requestMatchers("/api/v1/usuarios/**").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/api/v1/eventos/**").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/api/v1/participantes/**").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/api/v1/viajes/**", "/api/v1/viaje/**").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/api/v1/reportes/**").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/api/v1/scanner/eventos/**").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/api/v1/admin/**").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/api/v1/auth/me").hasAuthority("SCOPE_USER");
					auth.requestMatchers("/actuator/**").hasAuthority("SCOPE_USER");

					// 8. Cualquier otra petición autenticada requiere SCOPE_USER
					auth.anyRequest().hasAuthority("SCOPE_USER");
				})
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, authException) -> {
							response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_UNAUTHORIZED);
							response.setContentType("application/json;charset=UTF-8");
							response.getWriter().write("{\"status\":401,\"code\":\"SESSION_EXPIRED\",\"message\":\"Tu sesión ha expirado o es inválida. Inicia sesión nuevamente.\"}");
						})
						.accessDeniedHandler((request, response, accessDeniedException) -> {
							response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
							response.setContentType("application/json;charset=UTF-8");
							String message = accessDeniedException.getMessage();
							if (message == null || message.isBlank()) {
								message = "No tienes permisos suficientes para realizar esta acción.";
							}
							String escapedMessage = message.replace("\\", "\\\\").replace("\"", "\\\"");
							response.getWriter().write(
									"{\"status\":403,\"code\":\"FORBIDDEN\",\"message\":\"" + escapedMessage + "\"}");
						})
				)
				.sessionManagement(sess -> sess.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
				.addFilterAfter(tenantFilter, JwtFilter.class);
		return http.build();
	}

	// ==========================================================
	// Prevención de doble registro en Servlet Container (TENANT-03)
	// ==========================================================
	@Bean
	public FilterRegistrationBean<JwtFilter> jwtFilterRegistration(JwtFilter filter) {
		FilterRegistrationBean<JwtFilter> registration = new FilterRegistrationBean<>(filter);
		registration.setEnabled(false);
		return registration;
	}

	@Bean
	public FilterRegistrationBean<TenantFilter> tenantFilterRegistration(TenantFilter filter) {
		FilterRegistrationBean<TenantFilter> registration = new FilterRegistrationBean<>(filter);
		registration.setEnabled(false);
		return registration;
	}

	// ==========================================================
	// Reglas CORS (AUTH-14)
	// ==========================================================
	@Bean
	public CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration configuration = new CorsConfiguration();

		List<String> origins = corsAllowedOrigins == null
				? List.of()
				: corsAllowedOrigins.stream().map(String::trim).filter(o -> !o.isEmpty()).toList();

		if (origins.isEmpty()) {
			throw new IllegalStateException(
					"cors.allowed-origins está vacío. Define CORS_ALLOWED_ORIGINS con orígenes concretos (ej: http://localhost:5173).");
		}

		// M-22: '*' con allowCredentials(true) refleja cualquier origen con credenciales
		// y expone la API a peticiones autenticadas cross-site.
		if (origins.contains("*")) {
			throw new IllegalStateException("CORS_ALLOWED_ORIGINS no admite '*' con credenciales");
		}

		configuration.setAllowedOrigins(origins);

		configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Tenant-ID", "Accept", "X-Internal-Migration-Key", "Idempotency-Key"));
		configuration.setExposedHeaders(List.of("Authorization", "Retry-After"));
		configuration.setAllowCredentials(true);
		configuration.setMaxAge(86400L);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);

		return source;
	}

	// ==========================================================
	// Hasheador (Función hash unidireccional)
	// ==========================================================
	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}
}
