package ug.ugainsurance;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.domain.Client;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.Beneficiary;
import ug.ugainsurance.configuration.domain.Insurer;
import ug.ugainsurance.content.domain.Product;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Database rules added in SDD v1.5 (section 3.11). Each test rolls back. */
@SpringBootTest
@Transactional
class DataRulesTests {

    @Autowired
    EntityManager em;

    private Application draftApplication() {
        Insurer insurer = new Insurer();
        insurer.setCode("test-" + System.nanoTime());
        insurer.setName("Test Insurer");
        em.persist(insurer);
        Client client = new Client();
        client.setInsurerId(insurer.getId());
        client.setPhone("+256772123456");
        em.persist(client);
        Product product = new Product();
        product.setInsurerId(insurer.getId());
        product.setCode("funeral");
        product.setName("Funeral cover");
        product.setCategory("funeral");
        product.setBusinessClass("life");
        product.setClaimNoticeDays(30);
        em.persist(product);
        Application application = new Application();
        application.setInsurerId(insurer.getId());
        application.setClientId(client.getId());
        application.setProductId(product.getId());
        em.persist(application);
        return application;
    }

    private Beneficiary beneficiary(Application application, int share) {
        Beneficiary b = new Beneficiary();
        b.setInsurerId(application.getInsurerId());
        b.setApplication(application);
        b.setFirstName("Grace");
        b.setSurname("Namuli");
        b.setRelationship("sister");
        b.setSharePercent(share);
        return b;
    }

    @Test
    void beneficiariesCanChangeBeforeSigning() {
        Application application = draftApplication();
        Beneficiary b = beneficiary(application, 100);
        em.persist(b);
        em.flush();
        b.setSharePercent(60);
        em.persist(beneficiary(application, 40));
        em.flush();
        em.clear();

        Number total = (Number) em.createNativeQuery(
                        "select sum(share_percent) from beneficiaries where application_id = :id")
                .setParameter("id", application.getId()).getSingleResult();
        assertThat(total.intValue()).isEqualTo(100);
    }

    @Test
    void beneficiariesAreFrozenOnceSigned() {
        Application application = draftApplication();
        Beneficiary b = beneficiary(application, 100);
        em.persist(b);
        em.flush();
        em.createNativeQuery("update applications set status = 'signed' where id = :id")
                .setParameter("id", application.getId()).executeUpdate();

        b.setSharePercent(50);
        assertThatThrownBy(() -> em.flush()).hasStackTraceContaining("frozen after signing");
    }

    @Test
    void typedActorChecksAndPolicyClientKeyExist() {
        @SuppressWarnings("unchecked")
        List<String> names = em.createNativeQuery("""
                select conname from pg_constraint
                where conname in ('ck_claim_events_actor', 'ck_messages_sender',
                                  'fk_policies_confirmation_client')
                order by conname""").getResultList();
        assertThat(names).containsExactly(
                "ck_claim_events_actor", "ck_messages_sender", "fk_policies_confirmation_client");
    }
}
