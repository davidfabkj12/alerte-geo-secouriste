package com.lushi.secouriste.data.model

// --- Interventions (GET /secouristes/mes-alertes et GET /alertes/:id) ---

data class InterventionsResponse(
    val success: Boolean,
    val message: String?,
    val data: List<Intervention>?
)

data class AlerteDetailResponse(
    val success: Boolean,
    val message: String?,
    val data: Intervention?
)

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
    val a_rapport_fichier: Boolean?
)

// --- Profil du secouriste connecté (GET /secouristes/moi) ---

data class ProfilResponse(
    val success: Boolean,
    val message: String?,
    val data: ProfilSecouriste?
)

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

// --- Requêtes ---

data class StatutRequest(val statut: String)
data class PositionRequest(val latitude: Double, val longitude: Double)
data class DisponibiliteRequest(val statut: String) // en_service | hors_service

/** Réponse générique sans payload utile (statut/position/disponibilité). */
data class SimpleResponse(
    val success: Boolean,
    val message: String?
)

// --- Notification MQTT (topic notifications/secouriste/{userId}) ---
// Couvre la nouvelle alerte assignée (type='nouvelle_alerte') ET l'annulation
// par le citoyen d'une alerte prise en charge (statut='annulee').
data class NotificationSecouriste(
    val type: String?,
    val alerte_id: String,
    val type_incident: String?,
    val latitude: Double?,
    val longitude: Double?,
    val description: String?,
    val distance_m: Int?,
    val statut: String?,
    val timestamp: String?
)
