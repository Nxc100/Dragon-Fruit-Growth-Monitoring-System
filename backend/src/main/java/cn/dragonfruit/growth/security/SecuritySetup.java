package cn.dragonfruit.growth.security;

import cn.dragonfruit.growth.api.Reply;
import cn.dragonfruit.growth.db.Store;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;

@Configuration
public class SecuritySetup {
    private static final Set<String> OPEN = Set.of("/api/auth/login", "/api/auth/register");
    private static final Set<String> RESET_PATHS = Set.of("/api/auth/session", "/api/auth/logout", "/api/me/password");

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity security, Store store, Tokens tokens, ObjectMapper json) throws Exception {
        return security.csrf().disable().httpBasic().disable().formLogin().disable()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS).and()
                .exceptionHandling().authenticationEntryPoint((req, res, failure) ->
                        reject(res, json, 401, "UNAUTHENTICATED", "请登录后继续"))
                .accessDeniedHandler((req, res, failure) -> reject(res, json, 403, "ACCESS_DENIED", "当前角色没有该操作权限")).and()
                .authorizeRequests()
                .antMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register").permitAll()
                .antMatchers("/api/admin/**").hasRole("ADMIN")
                .antMatchers("/api/technician/**").hasRole("TECHNICIAN")
                .antMatchers("/api/monitoring/**", "/api/growth-records/**").hasAnyRole("ADMIN", "TECHNICIAN")
                .antMatchers("/api/**").authenticated()
                .anyRequest().denyAll().and()
                .addFilterBefore(new SessionFilter(store, tokens, json), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static void reject(HttpServletResponse response, ObjectMapper json, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(), new Reply(code, message, null));
    }

    private static final class SessionFilter extends OncePerRequestFilter {
        private final Store store;
        private final Tokens tokens;
        private final ObjectMapper json;

        private SessionFilter(Store store, Tokens tokens, ObjectMapper json) {
            this.store = store;
            this.tokens = tokens;
            this.json = json;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return "POST".equals(request.getMethod()) && OPEN.contains(request.getServletPath());
        }

        @Override
        protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
            String authorization = req.getHeader("Authorization");
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                chain.doFilter(req, res);
                return;
            }
            Actor actor = authenticate(authorization.substring(7));
            if (actor == null) {
                reject(res, json, 401, "UNAUTHENTICATED", "登录会话已失效，请重新登录");
                return;
            }
            if (actor.mustChangePassword() && !RESET_PATHS.contains(req.getServletPath())) {
                reject(res, json, 403, "PASSWORD_CHANGE_REQUIRED", "请先修改临时密码");
                return;
            }
            var authentication = new UsernamePasswordAuthenticationToken(actor, null, List.of(new SimpleGrantedAuthority("ROLE_" + actor.role())));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            chain.doFilter(req, res);
        }

        private Actor authenticate(String raw) {
            long id;
            long version;
            try {
                var jwt = tokens.read(raw);
                id = Long.parseLong(jwt.getSubject());
                if (!(jwt.getClaim("ver") instanceof Number session) || jwt.getExpiresAt() == null) return null;
                version = session.longValue();
            } catch (JwtException | IllegalArgumentException e) {
                return null;
            }
            var user = store.first("SELECT role_code, enabled, session_version, must_change_password FROM app_user WHERE id = ?", id);
            if (user == null || !Store.truth(user.get("enabled")) || Store.number(user.get("session_version")) != version) return null;
            return new Actor(id, (String) user.get("role_code"), version, Store.truth(user.get("must_change_password")));
        }
    }
}
