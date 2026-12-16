export const REFORMER_QUESTIONS = [
  {key: 'pratique', label: 'Quel type de Pilates as-tu déjà pratiqué ?', options: [
    ['JAMAIS', 'Jamais pratiqué'], ['TAPIS_SEUL', 'Tapis uniquement'],
    ['REFORMER_SEUL', 'Reformer uniquement'], ['TAPIS_ET_REFORMER', 'Tapis et Reformer'],
  ]},
  {key: 'duree', label: 'Depuis combien de temps pratiques-tu le Reformer régulièrement ?', options: [
    ['JAMAIS_PRATIQUE', 'Jamais pratiqué'],
    ['PAS_REGULIERE', 'Pas de pratique régulière'], ['MOINS_3_MOIS', 'Moins de 3 mois'],
    ['_3_A_6_MOIS', '3 à moins de 6 mois'], ['_6_A_12_MOIS', '6 à 12 mois'],
    ['PLUS_12_MOIS', 'Plus de 12 mois'],
  ]},
  {key: 'frequence', label: 'À quelle fréquence as-tu pratiqué ces trois derniers mois ?', options: [
    ['AUCUNE', 'Aucune séance'], ['MOINS_1_PAR_SEMAINE', 'Moins d’une fois par semaine'],
    ['ENVIRON_1_PAR_SEMAINE', 'Environ une fois par semaine'],
    ['_2_OU_PLUS_PAR_SEMAINE', 'Deux fois par semaine ou plus'],
  ]},
  {key: 'derniereSeance', label: 'Quand as-tu fait ta dernière séance de Reformer ?', options: [
    ['JAMAIS', 'Jamais'],
    ['MOINS_1_MOIS', 'Il y a moins d’un mois'], ['_1_A_3_MOIS', 'Il y a 1 à moins de 3 mois'],
    ['_3_A_6_MOIS', 'Il y a 3 à moins de 6 mois'], ['_6_A_12_MOIS', 'Il y a 6 à 12 mois'],
    ['PLUS_12_MOIS', 'Il y a plus de 12 mois'],
  ]},
  {key: 'autonomie', label: 'De combien d’aide as-tu besoin sur les exercices de base ?', options: [
    ['PAS_ENCORE_EVALUEE', 'Pas encore évaluée sur Reformer'],
    ['DECOUVRE', 'Je découvre les bases'], ['GUIDAGE_FREQUENT', 'J’ai souvent besoin d’aide'],
    ['QUELQUES_RAPPELS', 'Quelques rappels me suffisent'],
    ['AUTONOME', 'Je reste autonome quand le rythme ou la résistance change'],
  ]},
] as const;
