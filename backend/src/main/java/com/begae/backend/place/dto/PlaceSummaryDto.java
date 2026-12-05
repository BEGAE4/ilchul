package com.begae.backend.place.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PlaceSummaryDto {

    private String placeImageUrl;
    private String googlePlaceId;

    private String categoryName;

    private String placeName;

    private String x;

    private String y;

}
