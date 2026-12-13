package org.fream.features.multiplayer;

import lombok.Data;

import java.util.UUID;

/**
 * Message of the signaling WebSocket in both directions
 */
@Data
public class SignalingMessage {

    // REGISTER, BYE, OFFER, ANSWER, ICE_CANDIDATE, RELAY_PACKET, BROADCAST_CHAT, client -> server;
    // PEER_ONLINE, PEER_OFFLINE, MEMBERS_CHANGED, NETWORK_RECONFIGURED, server -> client
    private String type;

    // Sender
    private UUID senderId;

    // Receiver, Null if broadcast
    private UUID targetId;

    // ID of the Network
    private UUID networkId;

    // Payload of the message
    private String payload;
}