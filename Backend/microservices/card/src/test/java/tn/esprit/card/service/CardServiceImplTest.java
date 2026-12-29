package tn.esprit.card.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.card.client.*;
import tn.esprit.card.dto.CardRequest;
import tn.esprit.card.dto.CardPaymentValidationRequest;
import tn.esprit.card.entity.Card;
import tn.esprit.card.entity.CardSpend;
import tn.esprit.card.enums.CardStatus;
import tn.esprit.card.enums.LimitPeriod;
import tn.esprit.card.mapper.CardMapper;
import tn.esprit.card.repository.CardRepository;
import tn.esprit.card.repository.CardSpendRepository;
import tn.esprit.card.repository.CardStatusHistoryRepository;

class CardServiceImplTest {
    private tn.esprit.card.repository.UserProvisioningFenceRepository fences() {
        var repo = mock(tn.esprit.card.repository.UserProvisioningFenceRepository.class);
        when(repo.lock(any())).thenAnswer(call -> Optional.of(
                new tn.esprit.card.entity.UserProvisioningFence(call.getArgument(0))));
        return repo;
    }
    private tn.esprit.card.repository.WalletProvisioningFenceRepository walletFences() {
        var repo = mock(tn.esprit.card.repository.WalletProvisioningFenceRepository.class);
        when(repo.lock(any())).thenAnswer(call -> Optional.of(
                new tn.esprit.card.entity.WalletProvisioningFence(call.getArgument(0))));
        return repo;
    }
    @Test
    void cumulativeDailyLimitRejectsSecondPayment() {
        CardRepository cards = mock(CardRepository.class);
        CardSpendRepository spends = mock(CardSpendRepository.class);
        Card card = new Card();
        UUID cardId = UUID.randomUUID();
        card.setId(cardId);
        card.setUserId(UUID.randomUUID()); card.setWalletId(UUID.randomUUID());
        card.setStatus(CardStatus.ACTIVE);
        card.setExpiryMonth(12);
        card.setExpiryYear(2099);
        card.setLimitPeriod(LimitPeriod.DAILY);
        card.setSpendingLimit(new BigDecimal("100.00"));
        when(cards.findByIdForUpdate(cardId)).thenReturn(Optional.of(card));
        CardSpend first = new CardSpend(UUID.randomUUID(), cardId, new BigDecimal("70.00"),
                LocalDateTime.now(ZoneOffset.UTC));
        first.complete();
        when(spends.findByPaymentId(any())).thenReturn(Optional.empty());
        when(spends.findByCardId(cardId)).thenReturn(List.of(first));
        WalletClient walletClient = mock(WalletClient.class);
        when(walletClient.eligibility(eq(card.getWalletId()), any())).thenReturn(
                new WalletClient.Eligibility(card.getWalletId(), card.getUserId(), true, "TND"));
        CardServiceImpl service = new CardServiceImpl(cards, mock(CardStatusHistoryRepository.class),
                mock(CardMapper.class), mock(UserClient.class), walletClient,
                mock(ServiceTokenProvider.class), spends, mock(CardEvents.class), fences(), walletFences());
        assertThatThrownBy(() -> service.validatePayment(cardId,
                new CardPaymentValidationRequest(UUID.randomUUID(), new BigDecimal("40.00"))))
                .hasMessageContaining("plafond cumule");
        verify(spends, never()).save(any());
    }

    @Test
    void suspendedUserCannotUnblockCard() {
        CardRepository cards = mock(CardRepository.class);
        UserClient users = mock(UserClient.class);
        ServiceTokenProvider tokens = mock(ServiceTokenProvider.class);
        UUID cardId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Card card = new Card();
        card.setId(cardId); card.setUserId(userId); card.setStatus(CardStatus.BLOCKED);
        card.setExpiryMonth(12); card.setExpiryYear(2099);
        when(cards.findByIdForUpdate(cardId)).thenReturn(Optional.of(card));
        when(tokens.bearer()).thenReturn("Bearer service-token");
        when(users.eligibility(userId, "Bearer service-token"))
                .thenReturn(new UserClient.Eligibility(false, "SUSPENDED"));
        CardServiceImpl service = new CardServiceImpl(cards, mock(CardStatusHistoryRepository.class),
                mock(CardMapper.class), users, mock(WalletClient.class), tokens,
                mock(CardSpendRepository.class), mock(CardEvents.class), fences(), walletFences());
        assertThatThrownBy(() -> service.unblockCard(cardId)).hasMessageContaining("pas eligible");
        verify(cards, never()).save(any());
    }
    @Test
    void rejectsCardWhenWalletBelongsToAnotherUser() {
        CardRepository cards = mock(CardRepository.class);
        CardStatusHistoryRepository history = mock(CardStatusHistoryRepository.class);
        CardMapper mapper = mock(CardMapper.class);
        UserClient users = mock(UserClient.class);
        WalletClient wallets = mock(WalletClient.class);
        ServiceTokenProvider tokens = mock(ServiceTokenProvider.class);
        CardServiceImpl service = new CardServiceImpl(cards, history, mapper, users, wallets, tokens,
                mock(CardSpendRepository.class), mock(CardEvents.class), fences(), walletFences());
        UUID user = UUID.randomUUID();
        UUID wallet = UUID.randomUUID();
        when(tokens.bearer()).thenReturn("Bearer service-token");
        when(users.eligibility(user, "Bearer service-token"))
                .thenReturn(new UserClient.Eligibility(true, "OK"));
        when(wallets.eligibility(wallet, "Bearer service-token"))
                .thenReturn(new WalletClient.Eligibility(wallet, UUID.randomUUID(), true, "TND"));

        assertThatThrownBy(() -> service.createCard(new CardRequest(
                user, wallet, new BigDecimal("100.00"), LimitPeriod.DAILY)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(422));
        verifyNoInteractions(cards);
    }
}
