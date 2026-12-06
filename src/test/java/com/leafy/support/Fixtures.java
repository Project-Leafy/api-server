package com.leafy.support;

import com.leafy.global.type.LightLevel;
import com.leafy.global.type.WaterFrequency;
import com.leafy.plant.domain.PlantSpecies;
import com.leafy.plant.repository.PlantSpeciesRepository;
import org.springframework.boot.test.context.TestComponent;

import java.util.UUID;

/** 테스트 데이터. 학명은 unique 라서 매번 다르게 만든다. */
@TestComponent
public class Fixtures {

    private final PlantSpeciesRepository plantSpeciesRepository;

    public Fixtures(PlantSpeciesRepository plantSpeciesRepository) {
        this.plantSpeciesRepository = plantSpeciesRepository;
    }

    public PlantSpecies monstera() {
        return plantSpeciesRepository.save(PlantSpecies.builder()
                .scientificName("Monstera deliciosa " + UUID.randomUUID())
                .koreanName("몬스테라")
                .wateringFrequency(WaterFrequency.NORMAL)
                .sunlightLevel(LightLevel.MEDIUM)
                .optimalTempCelsius("18~27")
                .managementTipDetail("흙이 마르면 물을 주세요")
                .toxicityInfo("반려동물에게 독성이 있습니다")
                .build());
    }
}
