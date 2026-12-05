package com.begae.backend.place.controller;

import com.begae.backend.place.service.GooglePlacePhotos;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
public class PlacePhotoController {
    private final GooglePlacePhotos photos;

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Void> photoUnavailable(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/api/place/{placeId:[0-9]+}/photo")
    public ResponseEntity<?> photo(@PathVariable int placeId, @RequestParam(defaultValue = "false") boolean metadata) {
        var photo = photos.resolve(placeId);
        if (metadata) return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(photo);
        return ResponseEntity.status(HttpStatus.FOUND).location(photo.url()).cacheControl(CacheControl.noStore()).build();
    }
}
