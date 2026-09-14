package com.healingmap.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AdminUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbc;

    public AdminUserDetailsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        List<UserDetails> users = jdbc.query(
                "SELECT username, password_hash, role FROM admin_users WHERE username=? AND is_active",
                (rs, i) -> new User(rs.getString("username"), rs.getString("password_hash"),
                        List.of(new SimpleGrantedAuthority("ROLE_" + rs.getString("role")))),
                username);
        if (users.isEmpty()) throw new UsernameNotFoundException(username);
        return users.get(0);
    }
}
