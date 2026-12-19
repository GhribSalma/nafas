package com.royaume.backend.Service;

import com.royaume.backend.Entity.ReformerLevel;
import java.util.Map;

// Tree exported from the Royaume scikit-learn demonstration model (synthetic profiles).
final class ReformerDemoModel {
    private ReformerDemoModel() {}

    static ReformerLevel predict(Map<String, String> answers) {
        return predict(0, answers);
    }

    private static ReformerLevel predict(int node, Map<String, String> answers) {
        return switch (node) {
            case 0 -> predict("QUELQUES_RAPPELS".equals(answers.get("autonomie")) ? 16 : 1, answers);
            case 1 -> predict("AUTONOME".equals(answers.get("autonomie")) ? 3 : 2, answers);
            case 2 -> ReformerLevel.DEBUTANT;
            case 3 -> predict("ENVIRON_1_PAR_SEMAINE".equals(answers.get("frequence")) ? 13 : 4, answers);
            case 4 -> predict("2_OU_PLUS_PAR_SEMAINE".equals(answers.get("frequence")) ? 6 : 5, answers);
            case 5 -> ReformerLevel.DEBUTANT_PLUS;
            case 6 -> predict("3_A_6_MOIS".equals(answers.get("duree")) ? 12 : 7, answers);
            case 7 -> predict("6_A_12_MOIS".equals(answers.get("duree")) ? 11 : 8, answers);
            case 8 -> predict("PLUS_12_MOIS".equals(answers.get("duree")) ? 10 : 9, answers);
            case 9 -> ReformerLevel.DEBUTANT_PLUS;
            case 10 -> ReformerLevel.AVANCE;
            case 11 -> ReformerLevel.INTERMEDIAIRE;
            case 12 -> ReformerLevel.INTERMEDIAIRE;
            case 13 -> predict("PAS_REGULIERE".equals(answers.get("duree")) ? 15 : 14, answers);
            case 14 -> ReformerLevel.INTERMEDIAIRE;
            case 15 -> ReformerLevel.DEBUTANT_PLUS;
            case 16 -> ReformerLevel.DEBUTANT_PLUS;
            default -> throw new IllegalStateException("Nœud du modèle inconnu");
        };
    }
}
