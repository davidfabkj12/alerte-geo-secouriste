package com.lushi.secouriste.data.model

// --- Interventions (GET /secouristes/mes-alertes et GET /alertes/:id) ---

data class InterventionsResponse(
    override val success: Boolean,
    override val message: String?,
    val data: List<Intervention>?
) : ReponseApi

data class AlerteDetailResponse(
    override val success: Boolean,
    override val message: String?,
    val data: Intervention?
) : ReponseApi

/** Une alerte / intervention vue par le secouriste (citoyen joint). */
data class Intervention(
    val id: String,
    val type_incident: String,
    val statut: String,
    val latitude: Double,
    val longitude: Double,
    val description: String?,
    val created_at: String?,
    val prise_en_charge_at: String?,
    val cloture_at: String?,
    val citoyen_nom: String?,
    val citoyen_prenom: String?,
    val citoyen_telephone: String?,
    // Rapport d'intervention (présents dans le détail et l'historique).
    val rapport_texte: String?,
    val rapport_at: String?,
    val a_rapport_fichier: Boolean?,
    // Précision (mètres) et heure de la position envoyée avec le SOS : nulles si
    // l'application du citoyen ne les transmet pas.
    val precision_m: Double? = null,
    val position_at: String? = null,
    val attribuee: Boolean = false
)

// --- Profil du secouriste connecté (GET /secouristes/moi) ---

data class ProfilResponse(
    override val success: Boolean,
    override val message: String?,
    val data: ProfilSecouriste?
) : ReponseApi

data class ProfilSecouriste(
    val nom: String?,
    val prenom: String?,
    val email: String?,
    val telephone: String?,
    val statut: String?,
    val type_secouriste: String?,
    val organisation: String?,
    val organisation_type: String?
)

// --- Propositions en attente (GET /secouristes/mes-propositions) ---
// Avant d'être assignée, une alerte n'apparaît PAS dans mes-alertes : seule cette
// liste permet de la récupérer (notification MQTT manquée, app relancée…).

data class PropositionsResponse(
    override val success: Boolean,
    override val message: String?,
    val data: List<Proposition>?
) : ReponseApi

data class Proposition(
    val tentative_id: String,
    val distance_metres: Int?,
    val proposee_at: String?,
    val alerte_id: String,
    val type_incident: String,
    val latitude: Double,
    val longitude: Double,
    val description: String?,
    // Nombre de secouristes déjà sollicités avant (déclinés ou expirés) :
    // le secouriste sait que la proposition n'est pas neuve.
    val refus_precedents: Int?,
    // Précision (mètres) et heure de la position envoyée avec le SOS : nulles si
    // l'application du citoyen ne les transmet pas.
    val precision_m: Double? = null,
    val position_at: String? = null
)

// --- Requêtes ---

data class StatutRequest(val statut: String)
data class PositionRequest(val latitude: Double, val longitude: Double)
data class DisponibiliteRequest(val statut: String) // en_service | hors_service
data class RepondreRequest(val decision: String) // accepter | decliner

/** Réponse générique sans payload utile (statut/position/disponibilité). */
data class SimpleResponse(
    override val success: Boolean,
    override val message: String?
) : ReponseApi

// --- Notification MQTT (topic notifications/secouriste/{userId}) ---
// Couvre : une alerte proposée (type='nouvelle_alerte', à accepter/décliner via
// /repondre) ; une proposition restée sans réponse et relancée vers un autre
// secouriste (type='proposition_expiree', la bannière doit disparaître) ; une
// alerte rattachée à l'intervention en cours, même type/zone
// qu'une autre alerte (type='alerte_liee', purement informatif) ; et
// l'annulation par le citoyen d'une alerte prise en charge (statut='annulee').
data class NotificationSecouriste(
    val type: String?,
    val alerte_id: String,
    val alerte_principale_id: String?,
    val type_incident: String?,
    val latitude: Double?,
    val longitude: Double?,
    val description: String?,
    val distance_m: Int?,
    val statut: String?,
    val timestamp: String?,
    // Nombre de secouristes déjà sollicités avant (déclinés ou expirés).
    val refus_precedents: Int?,
    // Précision (mètres) et heure de la position envoyée avec le SOS : nulles si
    // l'application du citoyen ne les transmet pas.
    val precision_m: Double? = null,
    val position_at: String? = null
)
