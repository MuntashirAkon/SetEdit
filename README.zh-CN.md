# SetEdit

<!-- README-I18N:START -->
[English](./README.md) | **汉语**
<!-- README-I18N:END -->

4A Settings Database Editor 的开源版本

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
alt="Get it on F-Droid"
height="80" />](https://f-droid.org/packages/io.github.muntashirakon.setedit)

**警告**： 我不保证不当使用此工具所导致的问题能够被修复，我们也无法为此类问题提供帮助。我们只支持此应用，而不支持你设备的系统软件。如果你确实需要，Settings Database Editor（SetEdit）会非常有价值，但如果不小心，你很可能把事情搞砸。

默认情况下，为了保护你，Android 会阻止你修改 SECURE 和 GLOBAL 表。如果你使用的是 Android Jellybean 或更高版本，可以通过 ADB shell 使用以下命令移除此保护：

```shell
pm grant io.github.muntashirakon.setedit android.permission.WRITE_SECURE_SETTINGS
```
在更早的版本上，只能通过在已 root 的设备上将 SetEdit 安装到系统分区来移除此保护。

如果你不需要编辑任何项目，WRITE_SETTINGS 和 WRITE_SECURE_SETTINGS 两项权限都是可选的。

### Android 14 及更高版本
此应用需要以 API 22 为目标，因为从 API 23（Android M）起，不允许它在没有 root 或 ADB 等提升权限的情况下修改某些设置项
从 Android 14 起，新增了一项限制，阻止在未经提升权限的情况下安装以 API 22 或更早版本为目标的应用
你可以通过 ADB shell 使用以下命令安装该应用:

```shell
adb install --bypass-low-target-sdk-block SetEdit.apk
```

或者，从已 root 的 shell 中执行：

```shell
pm install --bypass-low-target-sdk-block SetEdit.apk
```

（将 SetEdit.apk 替换为实际文件名或路径）

### 许可证

GNU General Public License v3.0

### 致谢

[SetEdit by 4A](https://play.google.com/store/apps/details?id=by4a.setedit22)
