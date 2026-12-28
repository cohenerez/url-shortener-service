package com.erez.shortener.service;

import com.erez.shortener.exception.ApiException;
import com.erez.shortener.model.LoginSession;
import com.erez.shortener.model.User;
import com.erez.shortener.repository.SessionRepository;
import com.erez.shortener.repository.UserRepository;
import com.erez.shortener.security.SecretTokens;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/** Accounts of people who use the site: sign-up, login and profile. */
@Service
public class AccountService {

    public static final Duration SESSION_LENGTH = Duration.ofDays(30);
    /** BCrypt cannot use more. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final SessionRepository sessions;
    private final Clock clock;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final String unknownUserHash = passwords.encode("unknown");

    public AccountService(UserRepository users, SessionRepository sessions, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.clock = clock;
    }

    public User signUp(String name, String email, String password) {
        if (isTooLong(password)) {
            throw ApiException.badRequest("password is too long");
        }
        String normalized = normalize(email);
        if (users.existsByEmail(normalized)) {
            throw ApiException.emailTaken();
        }
        return save(new User(name.strip(), normalized, passwords.encode(password)));
    }

    public User logIn(String email, String password) {
        User user = users.findByEmail(normalize(email)).orElse(null);
        // Checks a password even for unknown emails, so that the response time does not reveal them.
        String hash = user == null ? unknownUserHash : user.getPasswordHash();
        if (isTooLong(password) || !passwords.matches(password, hash) || user == null) {
            throw ApiException.wrongLogin();
        }
        return user;
    }

    /** Returns the token for the session cookie. */
    public String startSession(User user) {
        String token = SecretTokens.create();
        sessions.save(new LoginSession(
                SecretTokens.hash(token), user.getId(), clock.instant().plus(SESSION_LENGTH)));
        return token;
    }

    public void endSession(String token) {
        sessions.deleteById(SecretTokens.hash(token));
    }

    /** The email is the login, so changing it requires the current password. */
    public User updateProfile(User user, String name, String email, String currentPassword) {
        String normalized = normalize(email);
        if (!normalized.equals(user.getEmail())) {
            if (user.getPasswordHash() == null || currentPassword == null || isTooLong(currentPassword)
                    || !passwords.matches(currentPassword, user.getPasswordHash())) {
                throw ApiException.wrongCurrentPassword();
            }
            if (users.existsByEmail(normalized)) {
                throw ApiException.emailTaken();
            }
        }
        user.changeProfile(name.strip(), normalized);
        return save(user);
    }

    private User save(User user) {
        try {
            return users.saveAndFlush(user);
        } catch (DuplicateKeyException e) {
            throw ApiException.emailTaken(); // Someone else took it at the same moment.
        }
    }

    private static boolean isTooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    private static String normalize(String email) {
        return email.toLowerCase(Locale.ROOT);
    }
}
