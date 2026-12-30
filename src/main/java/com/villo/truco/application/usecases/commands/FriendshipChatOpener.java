package com.villo.truco.application.usecases.commands;

import com.villo.truco.application.exceptions.ChatNotFoundException;
import com.villo.truco.application.ports.FriendshipParticipantsPort;
import com.villo.truco.application.ports.FriendshipParticipantsPort.AcceptedFriendship;
import com.villo.truco.domain.model.chat.Chat;
import com.villo.truco.domain.model.chat.valueobjects.ChatParentType;
import com.villo.truco.domain.ports.ChatQueryRepository;
import com.villo.truco.domain.ports.ChatRepository;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.LinkedHashSet;
import java.util.Objects;

/**
 * Abre el chat entre dos amigos y lo crea la primera vez. Hacia afuera el amigo se identifica por su
 * username; el id de la amistad sólo se usa como clave interna del chat.
 */
public final class FriendshipChatOpener {

  private final ChatQueryRepository chatQueryRepository;
  private final ChatRepository chatRepository;
  private final FriendshipParticipantsPort friendshipParticipantsPort;

  public FriendshipChatOpener(final ChatQueryRepository chatQueryRepository,
      final ChatRepository chatRepository,
      final FriendshipParticipantsPort friendshipParticipantsPort) {

    this.chatQueryRepository = Objects.requireNonNull(chatQueryRepository);
    this.chatRepository = Objects.requireNonNull(chatRepository);
    this.friendshipParticipantsPort = Objects.requireNonNull(friendshipParticipantsPort);
  }

  public Chat open(final String friendUsername, final PlayerId playerId) {

    final var friendship = this.friendshipParticipantsPort.findAccepted(friendUsername, playerId)
        .orElseThrow(() -> new ChatNotFoundException(ChatParentType.FRIENDSHIP, friendUsername));

    return this.chatQueryRepository.findByParentTypeAndParentId(ChatParentType.FRIENDSHIP,
        friendship.friendshipId()).orElseGet(() -> this.create(friendship));
  }

  private Chat create(final AcceptedFriendship friendship) {

    final var chat = Chat.create(ChatParentType.FRIENDSHIP, friendship.friendshipId(),
        new LinkedHashSet<>(friendship.participants()));
    // No se avisa la creación: CHAT_CREATED llevaría el id de la amistad, que es interno.
    chat.clearDomainEvents();
    this.chatRepository.save(chat);
    return chat;
  }

}
