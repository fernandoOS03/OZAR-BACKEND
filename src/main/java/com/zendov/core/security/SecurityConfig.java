package com.zendov.core.security;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.security.jwt.JwtFilter;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

	private static final Set<String> CSRF_SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

	private static final Set<String> PUBLIC_POST_CSRF_EXEMPT_PATHS = Set.of(
			"/api/v1/auth/login",
			"/api/v1/auth",
			"/api/v1/scanner/auth",
			"/api/v1/usuarios",
			"/api/v1/participantes/viaje/verificar",
			"/api/v1/viajes/verificar",
			"/api/v1/viaje/verificar",
			"/api/v1/participantes"
	);

	private static final Pattern PUBLIC_PATCH_VIAJE_PATTERN = Pattern.compile(
			"^/api/v1/(?:viajes|viaje|participantes/viaje)/[^/]+$");

	@Value("${cors.allowed-origins}")
	private List<String> corsAllowedOrigins;

	@Value("${SWAGGER_ENABLED:false}")
	private boolean swaggerEnabled;

	@Value("${app.cookie.name:${COOKIE_NAME:zendov_token}}")
	private String cookieName = "zendov_token";

	@Value("${app.cookie.secure:${COOKIE_SECURE:true}}")
	private boolean cookieSecure = true;

	@Value("${app.cookie.same-site:${COOKIE_SAME_SITE:Lax}}")
	private String cookieSameSite = "Lax";

	@Value("${app.cookie.path:${COOKIE_PATH:/}}")
	private String cookiePath = "/";

	// ==========================================================
	// Seguridad y Cadena de Filtros
	// ==========================================================
	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtFilter jwtFilter, TenantFilter tenantFilter,
			CorsConfigurationSource corsConfigurationSource) throws Exception {
		String resolvedCookiePath = (cookiePath != null && !cookiePath.isBlank()) ? cookiePath : "/";
		String resolvedSameSite = (cookieSameSite != null && !cookieSameSite.isBlank()) ? cookieSameSite : "Lax";
		CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		csrfTokenRepository.setCookiePath(resolvedCookiePath);
		csrfTokenRepository.setCookieCustomizer(builder -> builder
				.secure(cookieSecure)
				.sameSite(resolvedSameSite));

		CsrfTokenRequestAttributeHandler csrfRequestHandler = new CsrfTokenRequestAttributeHandler();
		csrfRequestHandler.setCsrfRequestAttributeName(null);

		http
				.cors(cors -> cors.configurationSource(corsConfigurationSource))
				.csrf(csrf -> csrf
						.csrfTokenRepository(csrfTokenRepository)
						.csrfTokenRequestHandler(csrfRequestHandler)
						.requireCsrfProtectionMatcher(csrfRequestMatcher())
				)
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
					auth.requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll();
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
					auth.requestMatchers("/actuator/**").denyAll();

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
		configuration.setAllowedHeaders(List.of(
				"Authorization", "Content-Type", "X-Tenant-ID", "Accept",
				"X-Internal-Migration-Key", "Idempotency-Key", "X-XSRF-TOKEN"));
		configuration.setExposedHeaders(List.of("Authorization", "Retry-After", "Content-Disposition"));
		configuration.setAllowCredentials(true);
		configuration.setMaxAge(86400L);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);

		return source;
	}

	// ==========================================================
	// Matcher CSRF (S-01): Exime métodos seguros, Bearer puro y
	// endpoints públicos sin cookie de autenticación.
	// ==========================================================
	private RequestMatcher csrfRequestMatcher() {
		return request -> {
			String method = request.getMethod();
			if (method == null || CSRF_SAFE_METHODS.contains(method.toUpperCase(Locale.ROOT))) {
				return false;
			}

			String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
			if (authHeader != null && authHeader.startsWith("Bearer ") && !authHeader.substring(7).trim().isEmpty()) {
				return false;
			}

			return hasAuthCookie(request) || !isPublicUnauthenticatedMutation(method, resolveApplicationPath(request));
		};
	}

	private boolean hasAuthCookie(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return false;
		}
		String resolvedCookieName = (cookieName != null && !cookieName.isBlank()) ? cookieName : "zendov_token";
		for (Cookie cookie : cookies) {
			if (resolvedCookieName.equals(cookie.getName())
					&& cookie.getValue() != null
					&& !cookie.getValue().isBlank()) {
				return true;
			}
		}
		return false;
	}

	private static boolean isPublicUnauthenticatedMutation(String method, String path) {
		if ("POST".equalsIgnoreCase(method)) {
			return PUBLIC_POST_CSRF_EXEMPT_PATHS.contains(path);
		}
		if ("PATCH".equalsIgnoreCase(method)) {
			return PUBLIC_PATCH_VIAJE_PATTERN.matcher(path).matches();
		}
		return false;
	}

	private static String resolveApplicationPath(HttpServletRequest request) {
		String uri = request.getRequestURI();
		if (uri == null) {
			return "";
		}
		String contextPath = request.getContextPath();
		if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
			uri = uri.substring(contextPath.length());
		}
		return uri;
	}

	// ==========================================================
	// Hasheador (Función hash unidireccional)
	// ==========================================================
	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}
}
