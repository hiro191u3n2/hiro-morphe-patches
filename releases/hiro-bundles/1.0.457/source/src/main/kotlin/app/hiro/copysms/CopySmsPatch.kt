package app.hiro.copysms

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.FormFactor
import app.morphe.patcher.patch.bytecodePatch

private object ExtensionResource

@Suppress("unused")
@JvmField
val copySmsPatch = bytecodePatch(
    name = "Android 17のコード受信・コピーを修正",
    description = "SMSの受信とコードのコピー、通知サービスの再接続を修正します。自動既読・自動消去の設定に従って、受信したSMSに対応するメッセージ通知を処理します。",
) {
    compatibleWith(
        Compatibility(
            "io.github.jd1378.otphelper", "Copy SMS Code", null, ApkFileType.APK,
            "#415F91", null, listOf(AppTarget("1.20.7", 55000, false, 24, null)),
            FormFactor.MOBILE,
        ),
    )
    extendWith { requireNotNull(ExtensionResource::class.java.getResourceAsStream("/extensions/copysms.mpe")) }
    execute {
        fixRebind(this)
        fixDelivery(this)
        fixClipboard(this)
        fixSmsActions(this)
        fixColdSms(this)
        fixReceiverCommit(this)
        fixNotificationEffects(this)
        fixSmsFormats(this)
        fixColdNotification(this)
        fixActivityAndBoot(this)
        fixRemovedNotifications(this)
        fixCopyOrder(this)
        fixWorkerMode(this)
        fixWorkerFallback(this)
        fixRuleSettings(this)
    }
}
