package com.begae.backend.place.service;

import com.begae.backend.place.domain.Place;
import com.begae.backend.place.repository.PlaceRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
public class GooglePlacePhotos {
    private static final Duration TIMEOUT = Duration.ofSeconds(6);
    private static final String PHOTO_FIELDS = "photos.name,photos.googleMapsUri,photos.authorAttributions.displayName";
    private final WebClient google;
    private final PlaceRepository places;

    public GooglePlacePhotos(@Qualifier("googleWebClient") WebClient google, PlaceRepository places) {
        this.google = google;
        this.places = places;
    }

    record SearchResult(List<Candidate> places) {}
    record Label(String text) {}
    record Location(double latitude, double longitude) {}
    record Candidate(String id, Label displayName, Location location, List<Photo> photos) {}
    record Photo(String name, String googleMapsUri, List<Author> authorAttributions) {}
    record Details(List<Photo> photos) {}
    record Media(String photoUri) {}
    public record Author(String displayName) {}
    public record Picture(URI url, String googleMapsUri, List<Author> authors) {}

    Mono<Candidate> match(String name, String x, String y) {
        if (name == null || x == null || y == null) return Mono.empty();
        final double longitude;
        final double latitude;
        try {
            longitude = Double.parseDouble(x);
            latitude = Double.parseDouble(y);
        } catch (NumberFormatException ignored) {
            return Mono.empty();
        }
        var center = Map.of("latitude", latitude, "longitude", longitude);
        var bias = Map.of("circle", Map.of("center", center, "radius", 500));
        return google.post().uri("/v1/places:searchText")
                .header("X-Goog-FieldMask", "places.id,places.displayName,places.location,places.photos.name,places.photos.googleMapsUri,places.photos.authorAttributions.displayName")
                .bodyValue(Map.of("textQuery", name, "languageCode", "ko", "locationBias", bias, "pageSize", 3))
                .retrieve().bodyToMono(SearchResult.class).timeout(TIMEOUT)
                .flatMapIterable(result -> result.places() == null ? List.of() : result.places())
                .filter(candidate -> samePlace(candidate, name, longitude, latitude))
                .next();
    }

    // Names alone can select another branch. Coordinates in the place table are WGS84.
    static boolean samePlace(Candidate candidate, String name, double longitude, double latitude) {
        if (candidate.id() == null || candidate.location() == null || candidate.displayName() == null
                || candidate.displayName().text() == null) return false;
        String expected = name.replaceAll("[\\s\\p{P}]", "");
        String actual = candidate.displayName().text().replaceAll("[\\s\\p{P}]", "");
        double north = (candidate.location().latitude() - latitude) * 111_320;
        double east = (candidate.location().longitude() - longitude) * 111_320 * Math.cos(Math.toRadians(latitude));
        double distance = Math.hypot(north, east);
        if (expected.isEmpty() || distance > 250) return false;
        if (expected.equalsIgnoreCase(actual)) return true;
        // A formal institution name may prefix the full local name, e.g. "총본산 조계사".
        if (distance > 75) return false;
        String label = candidate.displayName().text();
        if (label.endsWith(" " + name)) return true;

        // Some Korean listings append an English translation to the complete branch name.
        if (!name.matches(".*[가-힣].*") || !label.startsWith(name + " ")) return false;
        String translation = label.substring(name.length()).strip();
        return translation.matches("[A-Za-z][A-Za-z0-9 ,.'&()/-]*");
    }

    public Picture resolve(int placeId) {
        Place place = places.findById(placeId).orElseThrow(GooglePlacePhotos::missing);
        if (!Place.photoPath(placeId).equals(place.getPlaceImageUrl())) throw missing();

        try {
            List<Photo> photos = currentPhotos(place);
            if (photos == null || photos.isEmpty()) throw missing();
            Photo photo = photos.getFirst();
            Media media = google.get().uri(builder -> builder.path("/v1/").path(photo.name()).path("/media")
                            .queryParam("maxWidthPx", 640).queryParam("skipHttpRedirect", true).build())
                    .retrieve().bodyToMono(Media.class).timeout(TIMEOUT).block();
            if (media == null || media.photoUri() == null) throw missing();
            URI url = URI.create(media.photoUri());
            if (!"https".equals(url.getScheme()) || url.getHost() == null || !url.getHost().endsWith(".googleusercontent.com")) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            }
            return new Picture(url, photo.googleMapsUri(), photo.authorAttributions() == null ? List.of() : photo.authorAttributions());
        } catch (WebClientResponseException e) {
            if (e.getStatusCode().value() == 404) throw missing();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Place photo provider unavailable");
        }
    }

    private List<Photo> currentPhotos(Place place) {
        String previous = place.getGooglePlaceId();
        if (previous != null) {
            try {
                Details details = google.get().uri("/v1/places/{id}", previous)
                        .header("X-Goog-FieldMask", PHOTO_FIELDS)
                        .retrieve().bodyToMono(Details.class).timeout(TIMEOUT).block();
                return details == null ? List.of() : details.photos();
            } catch (WebClientResponseException.NotFound obsoleteId) {
                // Google can replace place IDs. Re-match by local name and location.
            }
        }

        Candidate match = match(place.getPlaceName(), String.valueOf(place.getX()), String.valueOf(place.getY()))
                .blockOptional().orElseThrow(GooglePlacePhotos::missing);
        places.updateGooglePlaceId(place.getPlaceId(), previous, match.id());
        return match.photos();
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Place photo unavailable");
    }
}
