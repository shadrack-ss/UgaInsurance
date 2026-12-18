package ug.ugainsurance;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.domain.Client;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.ApplicationDocument;
import ug.ugainsurance.audit.domain.AuditEvent;
import ug.ugainsurance.configuration.domain.Insurer;
import ug.ugainsurance.content.domain.Product;
import ug.ugainsurance.files.domain.StoredFile;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Saves and reloads rows whose column types the entity generator could not map on its own
 * (jsonb, PostGIS geography, identity columns). Runs against the local database; each test
 * rolls back.
 */
@SpringBootTest
@Transactional
class EntityMappingTests {

    private static final GeometryFactory WGS84 = new GeometryFactory(new PrecisionModel(), 4326);

    @Autowired
    EntityManager em;

    private Insurer insurer() {
        Insurer insurer = new Insurer();
        insurer.setCode("test-" + System.nanoTime());
        insurer.setName("Test Insurer");
        em.persist(insurer);
        return insurer;
    }

    @Test
    void jsonbListsAndMapsRoundTrip() {
        Insurer insurer = insurer();
        Product product = new Product();
        product.setInsurerId(insurer.getId());
        product.setCode("motor-comp");
        product.setName("Motor comprehensive");
        product.setCategory("motor");
        product.setBusinessClass("general");
        product.setClaimNoticeDays(30);
        product.setPaymentFrequencies(List.of(Map.of("frequency", "monthly", "enabled", true)));
        em.persist(product);
        em.flush();
        em.clear();

        Product loaded = em.find(Product.class, product.getId());
        assertThat(loaded.getPaymentFrequencies()).hasSize(1);
        assertThat(loaded.getPaymentFrequencies().getFirst()).containsEntry("frequency", "monthly");
        assertThat(loaded.getGraceDays()).isEqualTo(30);
        assertThat(loaded.getCreatedAt()).isNotNull();

        Insurer loadedInsurer = em.find(Insurer.class, insurer.getId());
        assertThat(loadedInsurer.getEnabledModules()).containsEntry("claim", true);
    }

    @Test
    void geographyPointRoundTrips() {
        Insurer insurer = insurer();
        Client client = new Client();
        client.setInsurerId(insurer.getId());
        client.setPhone("+256772123456");
        em.persist(client);
        Product product = new Product();
        product.setInsurerId(insurer.getId());
        product.setCode("motor");
        product.setName("Motor");
        product.setCategory("motor");
        product.setBusinessClass("general");
        product.setClaimNoticeDays(30);
        em.persist(product);
        Application application = new Application();
        application.setInsurerId(insurer.getId());
        application.setClientId(client.getId());
        application.setProductId(product.getId());
        em.persist(application);
        StoredFile file = new StoredFile();
        file.setInsurerId(insurer.getId());
        file.setStorageKey("test/" + System.nanoTime());
        file.setContentType("image/jpeg");
        file.setSizeBytes(1000L);
        em.persist(file);

        ApplicationDocument photo = new ApplicationDocument();
        photo.setInsurerId(insurer.getId());
        photo.setApplication(application);
        photo.setFileId(file.getId());
        photo.setKind("photo");
        photo.setGps(WGS84.createPoint(new Coordinate(32.6153, 0.3546))); // x = longitude, y = latitude
        em.persist(photo);
        em.flush();
        em.clear();

        ApplicationDocument loaded = em.find(ApplicationDocument.class, photo.getId());
        assertThat(loaded.getGps().getX()).isEqualTo(32.6153);
        assertThat(loaded.getGps().getY()).isEqualTo(0.3546);
        Object wkt = em.createNativeQuery("select ST_AsText(gps) from application_documents where id = :id")
                .setParameter("id", photo.getId()).getSingleResult();
        assertThat(wkt.toString()).isEqualTo("POINT(32.6153 0.3546)");
    }

    @Test
    void auditSequenceIsFilledByTheDatabase() {
        Insurer insurer = insurer();
        AuditEvent event = new AuditEvent();
        event.setInsurerId(insurer.getId());
        event.setActorType("system");
        event.setAction("test");
        event.setEntity("insurers");
        event.setHash("h");
        em.persist(event);
        em.flush();
        em.clear();
        AuditEvent loaded = em.find(AuditEvent.class, event.getId());
        assertThat(loaded.getSeq()).isNotNull();
        assertThat(loaded.getAt()).isNotNull();
    }
}
