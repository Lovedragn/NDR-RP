package com.dellivery.ndr.config;

import com.dellivery.ndr.domain.entity.BrandConfig;
import com.dellivery.ndr.repository.BrandConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BrandSeedInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BrandSeedInitializer.class);

    private final BrandConfigRepository brandRepo;

    public BrandSeedInitializer(BrandConfigRepository brandRepo) {
        this.brandRepo = brandRepo;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<BrandConfig> seeds = List.of(
                new BrandConfig("WAKEFIT", "Wakefit", "en", "Wakefit Delivery Support"),
                new BrandConfig("BOAT", "boAt", "en", "boAt Delivery Support"),
                new BrandConfig("MAMAEARTH", "Mamaearth", "en", "Mamaearth Delivery Support"),
                new BrandConfig("PLUM", "Plum", "en", "Plum Delivery Support"),
                new BrandConfig("SUGAR_COSMETICS", "Sugar Cosmetics", "en", "Sugar Cosmetics Support"),
                new BrandConfig("BEWAKOOF", "Bewakoof", "en", "Bewakoof Delivery Support"),
                new BrandConfig("LENSKART_LITE", "Lenskart Lite", "en", "Lenskart Lite Support"),
                new BrandConfig("BOMBAY_SHAVING_CO", "Bombay Shaving Co", "en", "Bombay Shaving Co Support"),
                new BrandConfig("SNITCH", "Snitch", "en", "Snitch Delivery Support"),
                new BrandConfig("THE_SOULED_STORE", "The Souled Store", "en", "The Souled Store Support"),
                new BrandConfig("DEFAULT", "Dellivery Partner Brand", "en", "Delivery Support")
        );
        int inserted = 0;
        for (BrandConfig cfg : seeds) {
            if (!brandRepo.existsById(cfg.getBrandCode())) {
                brandRepo.save(cfg);
                inserted++;
            }
        }
        log.info("[SEED] Brand seed check complete: totalSeeds={} inserted={}", seeds.size(), inserted);
    }
}
