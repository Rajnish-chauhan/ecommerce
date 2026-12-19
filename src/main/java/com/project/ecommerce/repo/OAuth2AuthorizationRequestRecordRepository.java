package com.project.ecommerce.repo;

import com.project.ecommerce.model.OAuth2AuthorizationRequestRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface OAuth2AuthorizationRequestRecordRepository extends MongoRepository<OAuth2AuthorizationRequestRecord, String> {
}
