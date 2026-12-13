package org.fream.gamemanagement.database.genre;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Implementation of Genre Interface as Entity
 */
@Entity
@Table(name = "genre")
@Getter
@Setter
@NoArgsConstructor
public class GenreEntity implements Genre {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String name;

    public GenreEntity(String name) {
        this.name = name;
    }
}