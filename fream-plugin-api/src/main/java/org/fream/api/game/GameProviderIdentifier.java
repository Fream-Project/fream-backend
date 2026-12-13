package org.fream.api.game;

import java.io.Serializable;

/**
 * Where a game is known at a metadata provider
 * Stored by the server as embeddable value, see META-INF/orm.xml of the server
 * @param providerName: String name of the provider as getProviderName
 * @param externalId: String ID of the game at the provider
 */
public record GameProviderIdentifier(String providerName, String externalId) implements Serializable {
}
