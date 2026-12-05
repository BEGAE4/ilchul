package com.begae.backend.place.service;

import com.begae.backend.place.domain.Place;
import com.begae.backend.place.repository.PlaceRepository;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class GooglePlacePhotosTest {
    @Test
    void resolvesLegacyImageThenUsesDetailsForLaterRequests() throws Exception {
        var repo = mock(PlaceRepository.class);
        var place = Place.builder().placeName("후암별채").x(126.98).y(37.55)
                .placeImageUrl("https://lh3.googleusercontent.com/expired").build();
        ReflectionTestUtils.setField(place, "placeId", 13);
        when(repo.findById(13)).thenReturn(Optional.of(place));
        String photo = """
                {"name":"places/abc/photos/one","googleMapsUri":"https://maps.google.com/example","authorAttributions":[{"displayName":"Photographer"}]}
                """.trim();
        try (var server = new MockWebServer()) {
            server.start();
            var service = new GooglePlacePhotos(WebClient.create(server.url("/").toString()), repo);
            server.enqueue(json("""
                    {"places":[{"id":"abc","displayName":{"text":"후암별채"},
                    "location":{"latitude":37.55,"longitude":126.98},"photos":[%s]}]}
                    """.formatted(photo)));
            server.enqueue(json("{\"photoUri\":\"https://lh3.googleusercontent.com/new\"}"));
            var picture = service.resolve(13);
            assertThat(place.getPlaceImageUrl()).isEqualTo("/api/place/13/photo");
            assertThat(picture.url().toString()).endsWith("/new");
            assertThat(picture.googleMapsUri()).isEqualTo("https://maps.google.com/example");
            assertThat(picture.authors()).extracting(GooglePlacePhotos.Author::displayName).containsExactly("Photographer");
            verify(repo).updateGooglePlaceId(13, null, "abc");
            assertThat(server.takeRequest().getPath()).isEqualTo("/v1/places:searchText");
            assertThat(server.takeRequest().getPath()).startsWith("/v1/places/abc/photos/one/media?");
            place.linkGooglePlace("abc");
            server.enqueue(json("{\"photos\":[" + photo.replace("/one", "/two") + "]}"));
            server.enqueue(json("{\"photoUri\":\"https://lh3.googleusercontent.com/newer\"}"));
            assertThat(service.resolve(13).url().toString()).endsWith("/newer");
            assertThat(server.takeRequest().getPath()).isEqualTo("/v1/places/abc");
            assertThat(server.takeRequest().getPath()).startsWith("/v1/places/abc/photos/two/media?");
        }
    }

    @Test
    void rejectsDistantBranchesAndPreservesUploadedPhotos() {
        var distant = new GooglePlacePhotos.Candidate("abc", new GooglePlacePhotos.Label("후암별채"),
                new GooglePlacePhotos.Location(37.56, 126.98), null);
        assertThat(GooglePlacePhotos.samePlace(distant, "후암별채", 126.98, 37.55)).isFalse();
        Place place = Place.builder().placeImageUrl("https://storage.example/ilchul/photo").build();
        ReflectionTestUtils.setField(place, "placeId", 13);
        place.linkGooglePlace("abc");
        assertThat(place.getPlaceImageUrl()).isEqualTo("https://storage.example/ilchul/photo");
    }

    @Test
    void acceptsAnEnglishAliasOnlyForTheSameNearbyKoreanBranch() {
        var sameBranch = new GooglePlacePhotos.Candidate("abc", new GooglePlacePhotos.Label("더클라임 문래점 Theclimb Mullae, Seoul"),
                new GooglePlacePhotos.Location(37.55, 126.98), null);
        assertThat(GooglePlacePhotos.samePlace(sameBranch, "더클라임 문래점", 126.98, 37.55)).isTrue();
        assertThat(GooglePlacePhotos.samePlace(sameBranch, "더클라임", 126.98, 37.55)).isFalse();
        assertThat(GooglePlacePhotos.samePlace(sameBranch, "더클라임 문래점", 126.98, 37.56)).isFalse();
    }

    private MockResponse json(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }
}
