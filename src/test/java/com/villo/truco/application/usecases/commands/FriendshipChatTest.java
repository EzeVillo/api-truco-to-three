package com.villo.truco.application.usecases.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.villo.truco.application.commands.SendMessageToParentCommand;
import com.villo.truco.application.exceptions.ChatNotFoundException;
import com.villo.truco.application.ports.FriendshipParticipantsPort.AcceptedFriendship;
import com.villo.truco.application.queries.GetChatByParentQuery;
import com.villo.truco.application.usecases.queries.GetChatByParentQueryHandler;
import com.villo.truco.domain.model.chat.events.ChatDomainEvent;
import com.villo.truco.domain.model.chat.valueobjects.ChatParentType;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.infrastructure.persistence.repositories.InMemoryChatRepositoryAdapter;
import com.villo.truco.support.TestPublicActorResolver;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Chat entre amigos")
class FriendshipChatTest {

  private static final String FRIENDSHIP_ID = UUID.randomUUID().toString();

  private final PlayerId juancho = PlayerId.generate();
  private final PlayerId martina = PlayerId.generate();
  private final Map<String, PlayerId> users = Map.of("juancho", this.juancho, "martina",
      this.martina);
  private final InMemoryChatRepositoryAdapter repository = new InMemoryChatRepositoryAdapter();
  private final List<ChatDomainEvent> published = new ArrayList<>();
  private final FriendshipChatOpener opener = new FriendshipChatOpener(this.repository,
      this.repository, (friend, requester) -> {
    final var friendId = this.users.get(friend);
    return friendId == null || friendId.equals(requester) || !this.users.containsValue(requester)
        ? Optional.empty() : Optional.of(
        new AcceptedFriendship(FRIENDSHIP_ID, List.of(this.juancho, this.martina)));
  });
  private final GetChatByParentQueryHandler get = new GetChatByParentQueryHandler(this.repository,
      this.opener, TestPublicActorResolver.guestStyle());
  private final SendMessageToParentCommandHandler send = new SendMessageToParentCommandHandler(
      this.repository, this.repository, this.published::addAll, this.opener);

  @Test
  @DisplayName("abrirlo por primera vez devuelve un chat vacío y los dos ven el mismo")
  void openingCreatesOneSharedChat() {

    final var own = this.get.handle(
        new GetChatByParentQuery(ChatParentType.FRIENDSHIP, "martina", this.juancho));
    final var other = this.get.handle(
        new GetChatByParentQuery(ChatParentType.FRIENDSHIP, "juancho", this.martina));

    assertThat(own.messages()).isEmpty();
    assertThat(own.sendState().canSendNow()).isTrue();
    assertThat(own.chatId()).isEqualTo(other.chatId());
  }

  @Test
  @DisplayName("identifica al amigo y nunca expone el id de la amistad")
  void neverExposesTheFriendshipId() {

    final var chat = this.get.handle(
        new GetChatByParentQuery(ChatParentType.FRIENDSHIP, "martina", this.juancho));

    assertThat(chat.parentId()).isEqualTo(TestPublicActorResolver.displayName(this.martina));
  }

  @Test
  @DisplayName("el mensaje le queda al amigo y sólo se avisa MESSAGE_SENT")
  void sendsMessageToFriend() {

    this.send.handle(
        new SendMessageToParentCommand(ChatParentType.FRIENDSHIP, "martina", this.juancho,
            "¿jugamos?"));

    final var chat = this.get.handle(
        new GetChatByParentQuery(ChatParentType.FRIENDSHIP, "juancho", this.martina));
    assertThat(chat.messages()).singleElement()
        .satisfies(message -> assertThat(message.content()).isEqualTo("¿jugamos?"));
    assertThat(this.published).extracting(ChatDomainEvent::getEventType)
        .containsExactly("MESSAGE_SENT");
  }

  @Test
  @DisplayName("quien no es amigo no puede leerlo ni escribir")
  void rejectsStrangers() {

    final var stranger = PlayerId.generate();

    assertThatThrownBy(() -> this.get.handle(
        new GetChatByParentQuery(ChatParentType.FRIENDSHIP, "martina", stranger))).isInstanceOf(
        ChatNotFoundException.class);
    assertThatThrownBy(() -> this.send.handle(
        new SendMessageToParentCommand(ChatParentType.FRIENDSHIP, "martina", stranger,
            "hola"))).isInstanceOf(ChatNotFoundException.class);
  }

}
