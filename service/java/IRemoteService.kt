package lucky.service.remote

import com.github.kr328.kaidl.BinderInterface

@BinderInterface
interface IRemoteService {
    fun lucky(): ILuckyManager
    fun profile(): IProfileManager
}