package org.fream.gamemanagement;

import org.fream.gamemanagement.database.genre.Genre;
import org.fream.gamemanagement.database.genre.GenreServiceInterface;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REST endpoints of the genres
 */
@RestController
@RequestMapping("/api/gm")
public class GenreController {

    private final GenreServiceInterface genreService;

    public GenreController(GenreServiceInterface genreService) {
        this.genreService = genreService;
    }

    @GetMapping("/genres")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getGenres() {
        Map<UUID, String> genres = new HashMap<>();
        List<? extends Genre> genresDB = genreService.findAll();

        for (Genre g : genresDB) {
            genres.put(g.getId(), g.getName());
        }

        return ResponseEntity.ok(genres);
    }
}