package com.bookstore.service;

import com.bookstore.dto.AdminDtos.AuthorCreateRequest;
import com.bookstore.dto.AdminDtos.Option;
import com.bookstore.entity.Author;
import com.bookstore.repository.AuthorRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class AuthorService {
    private final AuthorRepository authors;
    private final TransactionTemplate transaction;

    public AuthorService(AuthorRepository authors, PlatformTransactionManager manager) {
        this.authors = authors;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Option findOrCreate(AuthorCreateRequest request) {
        String key = request.name().toLowerCase(Locale.ROOT);
        String slug = slug(key);
        try {
            return transaction.execute(status -> {
                // Historical authors have human-readable slugs; reuse them by normalized name.
                var existing = authors.findAll(Sort.by("id")).stream()
                        .filter(a -> a.getName() != null && new AuthorCreateRequest(a.getName()).name()
                                .toLowerCase(Locale.ROOT).equals(key))
                        .findFirst();
                if (existing.isPresent()) return option(existing.get());
                var author = new Author();
                author.setName(request.name());
                author.setSlug(slug);
                return option(authors.saveAndFlush(author));
            });
        } catch (DataIntegrityViolationException conflict) {
            // Read the winning insert only after this transaction has rolled back.
            return transaction.execute(status -> authors.findBySlug(slug).map(this::option)
                    .orElseThrow(() -> conflict));
        }
    }

    private Option option(Author author) { return new Option(author.getId(), author.getName()); }

    private String slug(String key) {
        try {
            return "author-" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
