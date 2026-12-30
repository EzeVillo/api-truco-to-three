package com.villo.truco.application.assemblers;

import com.villo.truco.application.dto.ChatMessageDTO;
import com.villo.truco.application.dto.ChatMessagesDTO;
import com.villo.truco.application.dto.ChatSendStateDTO;
import com.villo.truco.application.ports.PublicActorResolver;
import com.villo.truco.domain.model.chat.ChatReadView;
import com.villo.truco.domain.model.chat.ChatSendStateView;
import com.villo.truco.domain.model.chat.valueobjects.ChatParentType;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Map;
import java.util.Objects;

public final class ChatMessagesDTOAssembler {

  private final PublicActorResolver publicActorResolver;

  public ChatMessagesDTOAssembler(final PublicActorResolver publicActorResolver) {

    this.publicActorResolver = Objects.requireNonNull(publicActorResolver);
  }

  /** En un chat entre amigos es el username del otro: el id de la amistad no se expone. */
  private static String publicParentId(final ChatReadView chat, final PlayerId viewer,
      final Map<PlayerId, String> actorNames) {

    if (chat.parentType() != ChatParentType.FRIENDSHIP) {
      return chat.parentId();
    }
    return chat.participants().stream().filter(participant -> !participant.equals(viewer))
        .map(actorNames::get).findFirst().orElseThrow();
  }

  public ChatMessagesDTO toDto(final ChatReadView chat, final PlayerId viewer,
      final ChatSendStateView sendState) {

    final var actorNames = this.publicActorResolver.resolveAll(chat.participants());

    final var messages = chat.messages().stream().map(
            message -> new ChatMessageDTO(message.id().value().toString(),
                actorNames.get(message.senderId()), message.content(), message.sentAt().toEpochMilli()))
        .toList();

    return new ChatMessagesDTO(chat.id().value().toString(), chat.parentType().name(),
        publicParentId(chat, viewer, actorNames), sendState == null ? null
        : new ChatSendStateDTO(sendState.canSendNow(), sendState.nextMessageAllowedAt()), messages);
  }

}
