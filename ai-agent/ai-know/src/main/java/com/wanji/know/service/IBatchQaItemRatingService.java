package com.wanji.know.service;

import com.wanji.know.domain.dto.BatchQaItemRatingRequest;

public interface IBatchQaItemRatingService {

    void saveRating(Long itemId, BatchQaItemRatingRequest body, String username);
}
