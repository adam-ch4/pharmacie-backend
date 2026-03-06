package pharmacie.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.model.CreateEmailOptions;

import pharmacie.dao.MedicamentRepository;
import pharmacie.entity.Categorie;
import pharmacie.entity.Fournisseur;
import pharmacie.entity.Medicament;

@Service
public class ApprovisionnementService {

    private final MedicamentRepository medicamentRepository;

    @Value("${resend.api.key}")
    private String resendApiKey;

    @Value("${resend.from.email}")
    private String fromEmail;

    public ApprovisionnementService(MedicamentRepository medicamentRepository) {
        this.medicamentRepository = medicamentRepository;
    }

    /**
     * Lance le processus d'approvisionnement : - Trouve les médicaments à
     * réapprovisionner - Envoie un mail personnalisé à chaque fournisseur
     * concerné
     */
    public String lancerApprovisionnement() throws InterruptedException {

        // 1. Trouver les médicaments à réapprovisionner
        List<Medicament> aReapprovisionner = medicamentRepository.findAll()
                .stream()
                .filter(m -> m.getUnitesEnStock() < m.getNiveauDeReappro())
                .toList();

        if (aReapprovisionner.isEmpty()) {
            return "Aucun médicament à réapprovisionner.";
        }

        // 2. Regrouper par fournisseur → catégorie → médicaments
        Map<Fournisseur, Map<Categorie, List<Medicament>>> parFournisseur = new HashMap<>();

        for (Medicament med : aReapprovisionner) {
            Categorie categorie = med.getCategorie();
            if (categorie == null) {
                continue;
            }

            for (Fournisseur fournisseur : categorie.getFournisseurs()) {
                parFournisseur
                        .computeIfAbsent(fournisseur, f -> new HashMap<>())
                        .computeIfAbsent(categorie, c -> new ArrayList<>())
                        .add(med);
            }
        }

        // 3. Envoyer un mail à chaque fournisseur
        Resend resend = new Resend(resendApiKey);
        int mailsEnvoyes = 0;

        for (Map.Entry<Fournisseur, Map<Categorie, List<Medicament>>> entry : parFournisseur.entrySet()) {
            Fournisseur fournisseur = entry.getKey();
            Map<Categorie, List<Medicament>> parCategorie = entry.getValue();

            String contenu = construireMailHtml(fournisseur, parCategorie);

            try {
                CreateEmailOptions params = CreateEmailOptions.builder()
                        .from(fromEmail)
                        .to("adamchabani12345@gmail.com")
                        .subject("Devis réappro - " + fournisseur.getNom() + " (" + fournisseur.getEmail() + ")")
                        .html(contenu)
                        .build();

                resend.emails().send(params);
                mailsEnvoyes++;

                // Pause pour respecter la limite de 2 requêtes/seconde
                Thread.sleep(600);

            } catch (ResendException e) {
                System.err.println("Erreur envoi mail à " + fournisseur.getEmail() + " : " + e.getMessage());
            }
        }

        return mailsEnvoyes + " mail(s) envoyé(s) sur " + parFournisseur.size() + " fournisseur(s) concerné(s).";
    }

    /**
     * Construit le contenu HTML du mail pour un fournisseur
     */
    private String construireMailHtml(Fournisseur fournisseur, Map<Categorie, List<Medicament>> parCategorie) {
        StringBuilder sb = new StringBuilder();

        sb.append("<h2>Bonjour ").append(fournisseur.getNom()).append(",</h2>");
        sb.append("<p>Nous vous contactons afin d'obtenir un devis de réapprovisionnement pour les médicaments suivants :</p>");

        for (Map.Entry<Categorie, List<Medicament>> entry : parCategorie.entrySet()) {
            Categorie categorie = entry.getKey();
            List<Medicament> medicaments = entry.getValue();

            sb.append("<h3>Catégorie : ").append(categorie.getLibelle()).append("</h3>");
            sb.append("<table border='1' cellpadding='8' style='border-collapse:collapse;'>");
            sb.append("<tr><th>Médicament</th><th>Stock actuel</th><th>Niveau de réappro</th></tr>");

            for (Medicament med : medicaments) {
                sb.append("<tr>")
                        .append("<td>").append(med.getNom()).append("</td>")
                        .append("<td>").append(med.getUnitesEnStock()).append("</td>")
                        .append("<td>").append(med.getNiveauDeReappro()).append("</td>")
                        .append("</tr>");
            }

            sb.append("</table><br/>");
        }

        sb.append("<p>Merci de nous transmettre votre devis dans les plus brefs délais.</p>");
        sb.append("<p>Cordialement,<br/>La Pharmacie N°3</p>");

        return sb.toString();
    }
}
