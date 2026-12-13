package org.fream.features.savegamesynchro;

import org.fream.features.savegamesynchro.entry.SaveBinding;
import org.fream.features.savegamesynchro.entry.SaveEntryKind;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One version of a cloud save archive, table save_archive
 * Former save_game table with one archive per game and no entries is no longer used
 */
@Entity
@Table(name = "save_archive", indexes = {
        @Index(name = "idx_save_archive_user_slot", columnList = "user_uuid, slot_key"),
        @Index(name = "idx_save_archive_owning_game", columnList = "owning_game_uuid")
})
@Getter
@Setter
public class SaveGameEntity implements SaveGame {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "user_uuid", nullable = false)
    private UUID userUUID;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SaveBinding binding;

    @Column(name = "owning_game_uuid")
    private UUID owningGameUUID;

    private String shareKey;

    @Column(nullable = false)
    private String entryName;

    private String slotDeviceId;

    @Column(name = "slot_key", nullable = false)
    private String slotKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SaveEntryKind kind;

    private UUID mediaId;

    private LocalDateTime modifiedOn;

    private String checksum;

    private String checksumType;

    private String deviceId;

    public SaveGameEntity() {}

    /**
     * Sets binding, game, key, name, device and the slot key from slot
     */
    public void setSlot(SaveSlot slot) {
        this.binding = slot.binding();
        this.owningGameUUID = slot.owningGameUUID();
        this.shareKey = slot.shareKey();
        this.entryName = slot.entryName();
        this.slotDeviceId = slot.deviceId();
        this.slotKey = slot.key();
    }
}
