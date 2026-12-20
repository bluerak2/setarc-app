import fs from 'fs';
import path from 'path';

const root = process.cwd();
const pkg = JSON.parse(fs.readFileSync(path.join(root, 'package.json'), 'utf-8'));
const appVersionName = String(pkg.version || '1.0.0');
const appVersionCode = Number(pkg.versionCode) || 23;

const androidMain = path.join(root, 'android', 'app', 'src', 'main');
const pkgDir = path.join(androidMain, 'java', 'app', 'setarc', 'workout');

if (!fs.existsSync(androidMain)) {
  console.error('android/ folder not found. Run `npx cap add android` first.');
  process.exit(1);
}

fs.mkdirSync(pkgDir, { recursive: true });

// 1. Copy Native Java Plugin, Foreground Service, and MainActivity
for (const file of ['MainActivity.java', 'SetarcRestPlugin.java', 'SetarcThemePlugin.java', 'RestTimerService.java', 'RestAlarmReceiver.java', 'SetarcWidgetPlugin.java', 'SetarcWidgetProvider.java']) {
  const src = path.join(root, 'native-android', file);
  const dst = path.join(pkgDir, file);
  fs.copyFileSync(src, dst);
  console.log('Copied:', dst);
}

// 2. Patch AndroidManifest.xml (permissions + specialUse foreground service)
const manifestPath = path.join(androidMain, 'AndroidManifest.xml');
let manifest = fs.readFileSync(manifestPath, 'utf-8');

const neededPerms = [
  'android.permission.POST_NOTIFICATIONS',
  'android.permission.FOREGROUND_SERVICE',
  'android.permission.FOREGROUND_SERVICE_SPECIAL_USE',
  'android.permission.VIBRATE',
  'android.permission.WAKE_LOCK',
  'android.permission.SCHEDULE_EXACT_ALARM'
];

for (const perm of neededPerms) {
  if (!manifest.includes(perm)) {
    manifest = manifest.replace(
      '</manifest>',
      `    <uses-permission android:name="${perm}" />\n</manifest>`
    );
  }
}

if (!manifest.includes('RestTimerService')) {
  const serviceBlock = `
        <service
            android:name=".RestTimerService"
            android:enabled="true"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Workout rest timer countdown in status bar with audio alerts" />
        </service>
        <receiver
            android:name=".RestAlarmReceiver"
            android:enabled="true"
            android:exported="false" />
    </application>`;
  manifest = manifest.replace('</application>', serviceBlock);
}

// v5.47 — 홈 화면 2×2 위젯(AppWidgetProvider) 등록
if (!manifest.includes('SetarcWidgetProvider')) {
  const widgetBlock = `
        <receiver
            android:name=".SetarcWidgetProvider"
            android:enabled="true"
            android:exported="true"
            android:label="@string/setarc_widget_label">
            <intent-filter>
                <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
            </intent-filter>
            <meta-data
                android:name="android.appwidget.provider"
                android:resource="@xml/setarc_widget_info" />
        </receiver>
    </application>`;
  manifest = manifest.replace('</application>', widgetBlock);
}

fs.writeFileSync(manifestPath, manifest, 'utf-8');
console.log('Patched AndroidManifest.xml');

// v1.0.4 — 앱 런처 이름(락핏)을 strings.xml 에도 명시적으로 고정한다 (capacitor.config.json appName 과 동일)
try {
  const capCfg = JSON.parse(fs.readFileSync(path.join(root, 'capacitor.config.json'), 'utf-8'));
  const appLabel = String(capCfg.appName || '락핏');
  const stringsPath = path.join(androidMain, 'res', 'values', 'strings.xml');
  if (fs.existsSync(stringsPath)) {
    let sx = fs.readFileSync(stringsPath, 'utf-8');
    sx = sx.replace(/(<string name="app_name">)[^<]*(<\/string>)/, `$1${appLabel}$2`);
    sx = sx.replace(/(<string name="title_activity_main">)[^<]*(<\/string>)/, `$1${appLabel}$2`);
    fs.writeFileSync(stringsPath, sx, 'utf-8');
    console.log('Patched strings.xml app_name =', appLabel);
  }
} catch (e) { console.warn('strings.xml patch skipped:', e.message); }

// 3. Copy monochrome white notification small icon + app launcher icons
const resDir = path.join(androidMain, 'res');
const drawableDir = path.join(resDir, 'drawable');
fs.mkdirSync(drawableDir, { recursive: true });
fs.copyFileSync(path.join(root, 'www', 'badge-96.png'), path.join(drawableDir, 'ic_stat_setarc.png'));

// 3-b. v5.47 — 홈 화면 2×2 위젯 리소스(layout · xml · drawable · values/values-night) 복사
function copyDir(srcDir, dstDir) {
  if (!fs.existsSync(srcDir)) return;
  fs.mkdirSync(dstDir, { recursive: true });
  for (const entry of fs.readdirSync(srcDir, { withFileTypes: true })) {
    const src = path.join(srcDir, entry.name);
    const dst = path.join(dstDir, entry.name);
    if (entry.isDirectory()) copyDir(src, dst);
    else fs.copyFileSync(src, dst);
  }
}
copyDir(path.join(root, 'native-android', 'widget', 'res'), resDir);
console.log('Copied widget resources into', resDir);

const mipmapFolders = ['mipmap-mdpi', 'mipmap-hdpi', 'mipmap-xhdpi', 'mipmap-xxhdpi', 'mipmap-xxxhdpi'];
const icon192 = path.join(root, 'www', 'icon-192-v14.png');
const icon512 = path.join(root, 'www', 'icon-512-v14.png');
const iconFg = path.join(root, 'www', 'icon-foreground-512.png');

for (const folder of mipmapFolders) {
  const dir = path.join(resDir, folder);
  if (fs.existsSync(dir)) {
    const srcIcon = (folder === 'mipmap-xxhdpi' || folder === 'mipmap-xxxhdpi') ? icon512 : icon192;
    fs.copyFileSync(srcIcon, path.join(dir, 'ic_launcher.png'));
    fs.copyFileSync(srcIcon, path.join(dir, 'ic_launcher_round.png'));
    fs.copyFileSync(fs.existsSync(iconFg) ? iconFg : srcIcon, path.join(dir, 'ic_launcher_foreground.png'));
  }
}

const bgColorPath = path.join(resDir, 'values', 'ic_launcher_background.xml');
fs.mkdirSync(path.dirname(bgColorPath), { recursive: true });
fs.writeFileSync(
  bgColorPath,
  '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#000000</color>\n</resources>\n',
  'utf-8'
);

// v1.0.9 — Good Lock Theme Park 유리(Glass)·모노크롬 대응: 3레이어 Adaptive Icon
//   <background> = 단색 @color/ic_launcher_background(#000000, 일반 모드 외관 유지)
//   <foreground> = native-android/icons/<밀도>/ic_launcher_foreground.png (글리프 밖 alpha=0)
//   <monochrome> = native-android/icons/<밀도>/ic_launcher_monochrome.png (단색 글리프, 테마 아이콘용)
// 기존에는 foreground 에 검정 사각형이 구워져 있어 Theme Park 유리 테마에서 검정 네모로 남았다.
// ※ 이 블록은 npm run sync:android(patch만 재실행)에서도 같은 결과가 나오도록 setup 스크립트 실행 순서와 무관하게 동작한다.
const iconSrcRoot = path.join(root, 'native-android', 'icons');
for (const folder of mipmapFolders) {
  const dir = path.join(resDir, folder);
  if (!fs.existsSync(dir)) continue;
  for (const [srcName, dstName] of [
    ['ic_launcher_foreground.png', 'ic_launcher_foreground.png'],
    ['ic_launcher_monochrome.png', 'ic_launcher_monochrome.png'],
  ]) {
    const srcIconFile = path.join(iconSrcRoot, folder, srcName);
    if (fs.existsSync(srcIconFile)) {
      fs.copyFileSync(srcIconFile, path.join(dir, dstName));
    }
  }
}
const anydpiDir = path.join(resDir, 'mipmap-anydpi-v26');
fs.mkdirSync(anydpiDir, { recursive: true });
const adaptiveIconXml = `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background"/>
    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome"/>
</adaptive-icon>
`;
fs.writeFileSync(path.join(anydpiDir, 'ic_launcher.xml'), adaptiveIconXml, 'utf-8');
fs.writeFileSync(path.join(anydpiDir, 'ic_launcher_round.xml'), adaptiveIconXml, 'utf-8');
console.log('Wrote 3-layer adaptive icon (background@color + transparent foreground + monochrome)');

// 4. Copy persistent signing keystore into android/app/ and wire signingConfigs in build.gradle
const srcKeystore = path.join(root, 'android-signing', 'setarc-dev.jks');
const dstKeystore = path.join(root, 'android', 'app', 'setarc-dev.jks');
if (fs.existsSync(srcKeystore)) {
  fs.copyFileSync(srcKeystore, dstKeystore);
  console.log('Copied persistent signing keystore:', dstKeystore);
}

const appGradlePath = path.join(root, 'android', 'app', 'build.gradle');
if (fs.existsSync(appGradlePath)) {
  let gradle = fs.readFileSync(appGradlePath, 'utf-8');
  gradle = gradle.replace(/versionCode\s+\d+/, `versionCode ${appVersionCode}`);
  gradle = gradle.replace(/versionName\s+"[^"]+"/, `versionName "${appVersionName}"`);

  if (!gradle.includes('setarc-dev.jks') && fs.existsSync(dstKeystore)) {
    const signingBlock = `
    signingConfigs {
        debug {
            storeFile file('setarc-dev.jks')
            storePassword 'repup2026dev'
            keyAlias 'repupdev'
            keyPassword 'repup2026dev'
        }
        release {
            if (file('setarc-release.jks').exists()) {
                storeFile file('setarc-release.jks')
                storePassword System.getenv('KEYSTORE_PASSWORD') ?: ''
                keyAlias System.getenv('KEY_ALIAS') ?: ''
                keyPassword System.getenv('KEY_PASSWORD') ?: ''
            }
        }
    }
    buildTypes {`;
    gradle = gradle.replace('    buildTypes {', signingBlock);
  }
  if (!gradle.includes('signingConfig signingConfigs.release')) {
    gradle = gradle.replace(
      'release {',
      'release {\n            if (file(\'setarc-release.jks\').exists()) { signingConfig signingConfigs.release }'
    );
  }
  fs.writeFileSync(appGradlePath, gradle, 'utf-8');
  console.log(`Updated app/build.gradle to v${appVersionName} (versionCode ${appVersionCode})`);
}

console.log(`Android native v${appVersionName} patch complete!`);
