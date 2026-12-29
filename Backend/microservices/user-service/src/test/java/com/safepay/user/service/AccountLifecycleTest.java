package com.safepay.user.service;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import com.safepay.user.entity.*;
import com.safepay.user.dto.UpdateStatusRequest;
import com.safepay.user.repository.UserRepository;
import com.safepay.user.messaging.UserEvents;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountLifecycleTest {
    @Test void closureRequiresSuspensionAndVerifiedFinancialChecks() {
        var repo = mock(UserRepository.class);
        var events = mock(UserEvents.class);
        var checks = mock(AccountClosureChecks.class);
        var service = new UserService(repo, events, checks);
        User user = new User(); UUID id = user.getId();
        when(repo.findByIdForUpdate(id)).thenReturn(Optional.of(user));
        when(repo.save(user)).thenReturn(user);
        assertThatThrownBy(() -> service.close(id, "Bearer admin")).hasMessageContaining("Suspendez");
        verifyNoInteractions(checks);
        user.setAccountStatus(AccountStatus.SUSPENDED);
        service.close(id, "Bearer admin");
        verify(checks).prepare(id, "Bearer admin");
        verify(events).userSuspended(id);
        assertThat(user.getAccountStatus()).isEqualTo(AccountStatus.CLOSED);
        service.close(id, "Bearer admin");
        verify(checks, times(1)).prepare(any(), any());
        assertThatThrownBy(() -> service.changeStatus(id, new UpdateStatusRequest(AccountStatus.ACTIVE), "Bearer admin"))
                .hasMessageContaining("CLOSED");
    }
    @Test void failedClosureNeverClosesTheAccount() {
        var repo = mock(UserRepository.class);
        var checks = mock(AccountClosureChecks.class);
        var service = new UserService(repo, mock(UserEvents.class), checks);
        User user = new User(); user.setAccountStatus(AccountStatus.SUSPENDED);
        when(repo.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        doThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE))
                .when(checks).prepare(user.getId(), "Bearer admin");
        assertThatThrownBy(() -> service.close(user.getId(), "Bearer admin")).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(user.getAccountStatus()).isEqualTo(AccountStatus.SUSPENDED);
        verify(repo, never()).save(any());
    }
}
