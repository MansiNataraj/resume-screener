package com.example.recruitmentplatform.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import com.example.recruitmentplatform.entity.User;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidRequestException;
import com.example.recruitmentplatform.repository.UserRepository;

/**
 * Resolves the currently authenticated User entity from Spring Security's
 * context. The JWT filter sets the authentication's principal name to the
 * user's email (see JwtAuthenticationFilter/CustomUserDetailsService), so
 * this is just a small, reusable lookup used anywhere a service needs to
 * know "who is making this request" - e.g. to stamp a JD with its owner,
 * or to attribute an audit log entry.
 */
@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public User getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new InvalidRequestException("No authenticated user in context");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new InvalidRequestException(
                        "Authenticated user not found: " + authentication.getName()));
    }

    /** Returns the current user's email, or null if there isn't one (e.g. AOP running outside a request). */
    public String getCurrentUserEmailOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated() ? authentication.getName() : null;
    }
}
