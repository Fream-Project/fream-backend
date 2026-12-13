package org.fream.gamemanagement.database.platform;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * {@link Platform} as entity
 */
@Entity
@Table(name = "platform")
@Getter
@Setter
@NoArgsConstructor
public class PlatformEntity implements Platform {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = PlatformServiceInterface.MAX_NAME)
    private String name;

    public PlatformEntity(String name) {
        this.name = name;
    }
}
