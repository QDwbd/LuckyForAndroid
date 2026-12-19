package lucky.service

import android.content.Intent
import android.os.IBinder
import lucky.service.remote.ILuckyManager
import lucky.service.remote.IRemoteService
import lucky.service.remote.IProfileManager
import lucky.service.remote.wrap
import lucky.service.util.cancelScope

class RemoteService : BaseService(), IRemoteService {
    private val binder = this.wrap()

    private var lucky: LuckyManager? = null
    private var profile: ProfileManager? = null
    private var luckyBinder: ILuckyManager? = null
    private var profileBinder: IProfileManager? = null

    override fun onCreate() {
        super.onCreate()

        lucky = LuckyManager(this)
        profile = ProfileManager(this)
        luckyBinder = lucky?.wrap() as ILuckyManager?
        profileBinder = profile?.wrap() as IProfileManager?
    }

    override fun onDestroy() {
        super.onDestroy()

        lucky?.cancelScope()
        profile?.cancelScope()
    }

    override fun onBind(intent: Intent?): IBinder {
        return binder
    }

    override fun lucky(): ILuckyManager {
        return luckyBinder!!
    }

    override fun profile(): IProfileManager {
        return profileBinder!!
    }
}