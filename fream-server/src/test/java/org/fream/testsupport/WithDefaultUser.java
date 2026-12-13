package org.fream.testsupport;

import org.springframework.security.test.context.support.WithMockUser;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Logged in normal user with the default rights of the role USER, as the authentication filter puts them
 * Kept in step with CorePermissions by CorePermissionsTest
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@WithMockUser(authorities = {
        "account.login",
        "account.quickconnect.approve",
        "profile.edit",
        "profile.media.picture",
        "profile.media.frame",
        "profile.media.background",
        "profile.media.card",
        "devices.manage",
        "store.view",
        "game.acquire",
        "runtime.download",
        "savegame.sync",
        "comment.read",
        "comment.write",
        "comment.media",
        "friends.use",
        "users.search",
        "profile.view.others",
        "chat.use",
        "chat.group.create",
        "chat.attachments",
        "chat.gifs",
        "call.voice",
        "call.screenshare",
        "multiplayer.create",
        "multiplayer.join",
        "multiplayer.invite",
        "remoteplay.own",
        "remoteplay.host",
        "remoteplay.join"
})
public @interface WithDefaultUser {
}
