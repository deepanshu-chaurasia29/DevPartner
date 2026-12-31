package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.LoginIdentity;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.LoginRepository;
import dev.devpartner.repo.ProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * A login is separate from the student's permanent profile.
 * <p>Responsibility — Resolve verified provider IDs, never merge by email and protect the last sign-in method.
 */
@Service
@RequiredArgsConstructor
public class AccountLoginService {
    private final ProfileRepository profiles;
    private final LoginRepository logins;

    @Transactional
    public String signIn(AccountIdentity login) {
        var existing = logins.findById(login.loginKey());
        if (existing.isPresent()) {
            String owner = existing.get().getOwnerId();
            var profile = lock(owner);
            requireSource(owner, login.loginKey());
            profile.refreshIdentity(login.forOwner(owner));
            return owner;
        }
        // An unlinked provider must never reclaim an old profile by its original key.
        String owner = profiles.existsById(login.loginKey()) ? "student:" + UUID.randomUUID() : login.loginKey();
        var profile = new Profile(login.forOwner(owner));
        String suggested = login.username() == null ? "" : login.username().toLowerCase(Locale.ROOT);
        if (!suggested.matches("[a-z][a-z0-9_-]{2,29}") || profiles.existsByHandleAndAccountIdNot(suggested, owner)) {
            var base = login.displayName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (!base.matches("[a-z].*")) base = "student";
            suggested = base.substring(0, Math.min(base.length(), 18)) + "_" + UUID.randomUUID().toString().substring(0, 8);
        }
        profile.setHandle(suggested);
        profiles.saveAndFlush(profile);
        logins.saveAndFlush(new LoginIdentity(login, owner));
        return owner;
    }

    public List<String> providers(String owner) {
        return logins.findAllByOwnerId(owner).stream().map(LoginIdentity::getProvider).toList();
    }

    @Transactional
    public void link(String owner, String source, AccountIdentity target) {
        lock(owner);
        requireSource(owner, source);
        if (logins.existsById(target.loginKey()) || providers(owner).contains(target.provider())) throw conflict();
        logins.saveAndFlush(new LoginIdentity(target, owner));
    }

    @Transactional
    public String disconnect(AccountIdentity current, String provider, boolean confirmed) {
        if (!confirmed) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        lock(current.accountId());
        requireSource(current.accountId(), current.loginKey());
        var rows = logins.findAllByOwnerId(current.accountId());
        if (rows.size() <= 1) throw conflict();
        var login = rows.stream().filter(row -> row.getProvider().equals(provider)).findFirst()
                .orElseThrow(AccountLoginService::conflict);
        logins.delete(login);
        return login.getLoginKey();
    }

    private void requireSource(String owner, String key) {
        if (logins.findById(key).filter(row -> row.getOwnerId().equals(owner)).isEmpty()) throw conflict();
    }

    private Profile lock(String owner) {
        return profiles.findByAccountId(owner).filter(Profile::active).orElseThrow(AccountLoginService::conflict);
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
