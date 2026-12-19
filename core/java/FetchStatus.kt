package lucky.core.model

import android.os.Parcel
import android.os.Parcelable
import lucky.core.util.Parcelizer
import kotlinx.serialization.Serializable

@Serializable
data class FetchStatus(
    val action: Action = Action.Unknown,
    val args: List<String> = emptyList(),
    val progress: Int = 0,
    val max: Int = 0
) : Parcelable {
    enum class Action {
        FetchConfiguration,
        FetchProviders,
        Verifying,
        Unknown,
    }

    override fun describeContents(): Int {
        return 0
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        Parcelizer.encodeToParcel(serializer(), dest, this)
    }

    companion object CREATOR : Parcelable.Creator<FetchStatus> {
        override fun createFromParcel(parcel: Parcel): FetchStatus {
            return Parcelizer.decodeFromParcel(serializer(), parcel)
        }

        override fun newArray(size: Int): Array<FetchStatus?> {
            return arrayOfNulls(size)
        }
    }
}