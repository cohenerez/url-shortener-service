package com.erez.shortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erez.shortener.model.BlockedDomain;
import com.erez.shortener.repository.BlockedDomainRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;

class DomainBlacklistTest {

    private final BlockedDomainRepository repository = mock();
    private final DomainBlacklist blacklist = new DomainBlacklist(repository);

    @BeforeEach
    void block() {
        when(repository.findAll()).thenReturn(List.of(new BlockedDomain("evil.example"), new BlockedDomain("192.0.2.1")));
        blacklist.refresh();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://evil.example", "http://EVIL.example:8080/a?b#c", "https://evil.example./", "https://a.b.evil.example/",
            "https://user:secret@evil.example/", "http://192.0.2.1/"
    })
    void blocksTheWebsiteAndItsSubdomains(String url) {
        assertThat(blacklist.blocks(url)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example", "https://notevil.example", "https://evil.example.com", "https://good.example/evil.example",
            "https://evil.example@good.example/", "http://192.0.2.11/", "http://[::1]/"
    })
    void leavesOtherWebsitesAlone(String url) {
        assertThat(blacklist.blocks(url)).isFalse();
    }

    @Test
    void aSlowOlderAnswerDoesNotReplaceANewerOne() {
        when(repository.findAll())
                .thenAnswer(slow -> {
                    blacklist.refresh();
                    return List.of();
                })
                .thenReturn(List.of(new BlockedDomain("new.example")));
        blacklist.refresh();
        assertThat(blacklist.blocks("https://new.example")).isTrue();
    }

    @Test
    void keepsTheLastListWhileTheDatabaseIsDown() {
        when(repository.findAll()).thenThrow(new DataAccessResourceFailureException("down"));
        blacklist.refresh();
        assertThat(blacklist.blocks("https://evil.example")).isTrue();
    }
}
