package ph.utilitywatcher.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Unknown fields are ignored so the server can add some without breaking installed apps. */
val ApiJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

@Serializable
enum class Kind(val label: String, val unit: String) {
    @SerialName("electric") ELECTRIC("Electricity", "kWh"),
    @SerialName("water") WATER("Water", "m³"),
}

/** Electric uses [perKwh]; water uses [minimum] (first 10 m³) and four [tiers] per m³: 11-20, 21-30, 31-40, 41+. */
@Serializable
data class Rate(val perKwh: String? = null, val minimum: String? = null, val tiers: List<String>? = null)

@Serializable
data class VerifiedRate(val period: String, val rate: Rate, val people: Int)

@Serializable
data class Utility(
    val id: String, val kind: Kind, val code: String? = null, val name: String, val region: String, val area: String,
    val latest: VerifiedRate? = null, val pending: Int = 0,
) {
    val shortName: String get() = code ?: name
}

@Serializable
enum class Status(val label: String) {
    @SerialName("pending") PENDING("Being checked"),
    @SerialName("verified") VERIFIED("Verified"),
    @SerialName("rejected") REJECTED("Not accepted"),
    @SerialName("superseded") SUPERSEDED("Another rate won"),
}

@Serializable
enum class Source(val label: String) {
    @SerialName("bill") BILL("My bill"),
    @SerialName("official_post") OFFICIAL_POST("Official post"),
    @SerialName("office") OFFICE("Utility office"),
}

@Serializable
data class Contribution(
    val id: Long, val utilityId: String, val utilityName: String, val kind: Kind, val period: String, val rate: Rate,
    val source: Source, val sourceUrl: String? = null, val status: Status, val needsReview: Boolean = false,
    val confirms: Int, val disputes: Int, val by: String,
)

@Serializable
data class Me(val id: Long, val displayName: String, val role: String, val points: Int) {
    val isModerator: Boolean get() = role == "moderator"
}

@Serializable data class Leader(val rank: Int, val id: Long, val name: String, val points: Int, val verified: Int)
@Serializable data class Leaderboard(val top: List<Leader>, val me: Leader? = null)
@Serializable data class Items<T>(val items: List<T>, val next: Long? = null)
@Serializable data class Session(val token: String, val created: Boolean, val me: Me)
@Serializable data class Submitted(val id: Long, val merged: Boolean, val status: Status)
@Serializable data class VoteResult(val status: Status)
@Serializable data class NewContribution(val utilityId: String, val period: String, val rate: Rate, val source: Source, val sourceUrl: String? = null)
@Serializable data class ApiErrorBody(val error: Detail) {
    @Serializable data class Detail(val code: String, val message: String)
}
