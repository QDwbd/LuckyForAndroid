package lucky.core.model

import android.os.Parcel
import android.os.Parcelable
import lucky.core.util.Parcelizer
import kotlinx.serialization.Serializable

@Serializable
data class Provider(
    val name: String,
    val type: Type = Type.Unknown,
    val vehicleType: VehicleType = VehicleType.Unknown,
    val updatedAt: Long = 0,
    val upload: Long = 0,
    val download: Long = 0,
    val total: Long = 0,
    val expire: Long = 0,
    val ruleCount: Int = 0,
    val behavior: String = "",
    val proxyCount: Int = 0
) : Parcelable, Comparable<Provider> {
    enum class Type {
        Proxy, Rule, Unknown
    }

    enum class VehicleType {
        HTTP, File, Inline, Compatible, Unknown
    }

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        Parcelizer.encodeToParcel(serializer(), parcel, this)
    }

    override fun describeContents(): Int {
        return 0
    }

    override fun compareTo(other: Provider): Int {
        return compareValuesBy(this, other, Provider::type, Provider::name)
    }

    companion object CREATOR : Parcelable.Creator<Provider> {
        override fun createFromParcel(parcel: Parcel): Provider {
            return Parcelizer.decodeFromParcel(serializer(), parcel)
        }

        override fun newArray(size: Int): Array<Provider?> {
            return arrayOfNulls(size)
        }
    }
}
