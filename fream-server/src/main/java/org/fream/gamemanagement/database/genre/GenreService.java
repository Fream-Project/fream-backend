package org.fream.gamemanagement.database.genre;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Genre Service Interface Implementation
 */
@Service
public class GenreService implements GenreServiceInterface {

    private final GenreRepository genreRepository;

    public GenreService(GenreRepository genreRepository) {
        this.genreRepository = genreRepository;
    }

    /**
     * Genre by name
     * @param name: String name
     * @return Optional genre
     */
    @Override
    public Optional<GenreEntity> findByName(String name) {
        return genreRepository.findByName(name);
    }

    /**
     * All genres
     * @return List of genres
     */
    @Override
    public List<GenreEntity> findAll() {
        return genreRepository.findAll();
    }

    /**
     * Genres by ids
     * @param uuids: List of ids
     * @return List of genres
     */
    @Override
    public List<GenreEntity> findByUUIDs(List<UUID> uuids) {
        return genreRepository.findAllById(uuids);
    }

    /**
     * Names of genres by ids
     * @param uuids: List of ids
     * @return List of names
     */
    @Override
    public List<String> findNamesByUUIDs(List<UUID> uuids) {
        // Stream all GenreEntities to Name Strings to List
        return genreRepository.findAllById(uuids).stream()
                .map(GenreEntity::getName)
                .toList();
    }

    /**
     * Genre of a name, created if missing
     * @param name: String name
     * @return GenreEntity existing or new
     */
    @Override
    @Transactional
    public GenreEntity createGenre(String name) {
        // Check if Genre already exists, return it or create new Genre by name, save it and return it
        return this.findByName(name)
                .orElseGet(() -> {
                    GenreEntity genre = new GenreEntity(name);
                    return genreRepository.save(genre);
                });
    }

    /**
     * Saves a genre loaded by this service
     * @param genre: Genre to save
     */
    @Override
    @Transactional
    public void save(Genre genre) {
        if (!(genre instanceof GenreEntity entity)) {
            throw new IllegalArgumentException("Genre " + genre.getId() + " was not loaded by the GenreService");
        }
        genreRepository.save(entity);
    }
}