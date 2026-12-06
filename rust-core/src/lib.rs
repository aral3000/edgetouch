use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, MutexGuard};

const SIDE_LEFT: u8 = 0;
const SIDE_RIGHT: u8 = 1;

const ACTION_LOCK: i32 = 0;
const ACTION_SCREENSHOT: i32 = 1;
const ACTION_VOL_UP: i32 = 2;
const ACTION_VOL_DOWN: i32 = 3;
const ACTION_POWER: i32 = 4;

const SCREENSHOT_HIDE_DELAY_MS: i32 = 160;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Config {
    pub side: u8,
    pub y_percent: u8,
    pub opacity_percent: u8,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            side: SIDE_RIGHT,
            y_percent: 50,
            opacity_percent: 45,
        }
    }
}

impl Config {
    fn from_raw(side: i32, y_percent: i32, opacity_percent: i32) -> Self {
        Self {
            side: if side == SIDE_LEFT as i32 {
                SIDE_LEFT
            } else {
                SIDE_RIGHT
            },
            y_percent: y_percent.clamp(5, 95) as u8,
            opacity_percent: opacity_percent.clamp(15, 100) as u8,
        }
    }
}

#[derive(Debug, Default)]
pub struct EngineState {
    pub config: Config,
    pub expanded: bool,
    pub config_path: Option<PathBuf>,
}

static STATE: Mutex<EngineState> = Mutex::new(EngineState {
    config: Config {
        side: SIDE_RIGHT,
        y_percent: 50,
        opacity_percent: 45,
    },
    expanded: false,
    config_path: None,
});

fn lock_state() -> MutexGuard<'static, EngineState> {
    STATE.lock().unwrap_or_else(|e| e.into_inner())
}

pub fn pack_state(state: &EngineState) -> i32 {
    let c = state.config;
    (c.side as i32)
        | ((c.y_percent as i32) << 8)
        | ((c.opacity_percent as i32) << 16)
        | ((if state.expanded { 1 } else { 0 }) << 24)
}

pub fn compute_window_y(
    y_percent: u8,
    expanded: bool,
    screen_height: i32,
    handle_height: i32,
    strip_height: i32,
) -> i32 {
    let sh = screen_height.max(0);
    let h = if expanded {
        strip_height.max(0)
    } else {
        handle_height.max(0)
    };
    let anchor_y = ((y_percent as i64 * sh as i64) / 100) as i32;
    let max_y = (sh - h).max(0);
    (anchor_y - h / 2).clamp(0, max_y)
}

pub fn on_action_click(state: &mut EngineState, action_id: i32) -> i32 {
    state.expanded = false;
    match action_id {
        ACTION_LOCK | ACTION_VOL_UP | ACTION_VOL_DOWN | ACTION_POWER => action_id,
        ACTION_SCREENSHOT => (SCREENSHOT_HIDE_DELAY_MS << 8) | action_id,
        _ => -1,
    }
}

pub fn load_config_file(path: &Path) -> Config {
    let Ok(raw) = fs::read_to_string(path) else {
        return Config::default();
    };
    let mut side = SIDE_RIGHT as i32;
    let mut y_percent = 50_i32;
    let mut opacity_percent = 45_i32;

    for line in raw.lines() {
        let Some((k, v)) = line.split_once('=') else {
            continue;
        };
        let Ok(num) = v.trim().parse::<i32>() else {
            continue;
        };
        match k.trim() {
            "side" => side = num,
            "y_percent" => y_percent = num,
            "opacity_percent" => opacity_percent = num,
            _ => {}
        }
    }
    Config::from_raw(side, y_percent, opacity_percent)
}

pub fn save_config_file(path: &Path, cfg: Config) -> bool {
    if let Some(parent) = path.parent() {
        if !parent.as_os_str().is_empty() && fs::create_dir_all(parent).is_err() {
            return false;
        }
    }
    let tmp_path = PathBuf::from(format!("{}.tmp", path.display()));
    let body = format!(
        "side={}\ny_percent={}\nopacity_percent={}\n",
        cfg.side, cfg.y_percent, cfg.opacity_percent
    );
    let Ok(mut f) = fs::File::create(&tmp_path) else {
        return false;
    };
    if f.write_all(body.as_bytes()).is_err() || f.sync_all().is_err() {
        let _ = fs::remove_file(&tmp_path);
        return false;
    }
    drop(f);
    if fs::rename(&tmp_path, path).is_err() {
        let _ = fs::remove_file(&tmp_path);
        return false;
    }
    true
}

#[no_mangle]
pub extern "system" fn Java_id_edgetouch_app_RustBridge_nativeInit(
    mut env: JNIEnv,
    _class: JClass,
    config_path: JString,
) {
    let Ok(path_str) = env.get_string(&config_path) else {
        return;
    };
    let path = PathBuf::from(path_str.to_str().unwrap_or_default());
    if path.as_os_str().is_empty() {
        return;
    }
    let loaded = load_config_file(&path);
    let mut state = lock_state();
    state.config = loaded;
    state.config_path = Some(path);
}

#[no_mangle]
pub extern "system" fn Java_id_edgetouch_app_RustBridge_nativeGetConfigPacked(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    let state = lock_state();
    pack_state(&state)
}

#[no_mangle]
pub extern "system" fn Java_id_edgetouch_app_RustBridge_nativeSetConfig(
    _env: JNIEnv,
    _class: JClass,
    side: jint,
    y_percent: jint,
    opacity_percent: jint,
) -> jint {
    let mut state = lock_state();
    state.config = Config::from_raw(side, y_percent, opacity_percent);
    pack_state(&state)
}

#[no_mangle]
pub extern "system" fn Java_id_edgetouch_app_RustBridge_nativeSaveConfig(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    let state = lock_state();
    let ok = state
        .config_path
        .as_deref()
        .is_some_and(|p| save_config_file(p, state.config));
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_id_edgetouch_app_RustBridge_nativeSetExpanded(
    _env: JNIEnv,
    _class: JClass,
    expanded: jboolean,
) -> jboolean {
    let mut state = lock_state();
    state.expanded = expanded != JNI_FALSE;
    if state.expanded {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_id_edgetouch_app_RustBridge_nativeComputeWindowY(
    _env: JNIEnv,
    _class: JClass,
    screen_height: jint,
    handle_height: jint,
    strip_height: jint,
) -> jint {
    let state = lock_state();
    compute_window_y(
        state.config.y_percent,
        state.expanded,
        screen_height,
        handle_height,
        strip_height,
    )
}

#[no_mangle]
pub extern "system" fn Java_id_edgetouch_app_RustBridge_nativeOnActionClick(
    _env: JNIEnv,
    _class: JClass,
    action_id: jint,
) -> jint {
    let mut state = lock_state();
    on_action_click(&mut state, action_id)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clamps_config_extremes() {
        let low = Config::from_raw(-999, 0, -5);
        assert_eq!(low.side, SIDE_RIGHT);
        assert_eq!(low.y_percent, 5);
        assert_eq!(low.opacity_percent, 15);

        let left = Config::from_raw(0, 999, 999);
        assert_eq!(left.side, SIDE_LEFT);
        assert_eq!(left.y_percent, 95);
        assert_eq!(left.opacity_percent, 100);
    }

    #[test]
    fn packs_state_bits_correctly() {
        let state = EngineState {
            config: Config {
                side: SIDE_LEFT,
                y_percent: 72,
                opacity_percent: 85,
            },
            expanded: true,
            config_path: None,
        };
        let packed = pack_state(&state);
        assert_eq!(packed & 0xFF, 0);
        assert_eq!((packed >> 8) & 0xFF, 72);
        assert_eq!((packed >> 16) & 0xFF, 85);
        assert_eq!((packed >> 24) & 0xFF, 1);
    }

    #[test]
    fn computes_window_y_with_clamping() {
        // Center on 1600px screen with 160px handle -> 800 - 80 = 720
        assert_eq!(compute_window_y(50, false, 1600, 160, 500), 720);
        // Top 5% clamps at 0
        assert_eq!(compute_window_y(5, true, 1600, 160, 500), 0);
        // Bottom 95% clamps at screen_height - strip_height = 1100
        assert_eq!(compute_window_y(95, true, 1600, 160, 500), 1100);
        // Landscape / small screen where strip_height > screen_height -> 0
        assert_eq!(compute_window_y(50, true, 400, 160, 500), 0);
    }

    #[test]
    fn action_click_collapses_and_delays_screenshot() {
        let mut state = EngineState {
            expanded: true,
            ..Default::default()
        };
        let res_ss = on_action_click(&mut state, ACTION_SCREENSHOT);
        assert!(!state.expanded);
        assert_eq!(res_ss, (160 << 8) | ACTION_SCREENSHOT);

        state.expanded = true;
        let res_lock = on_action_click(&mut state, ACTION_LOCK);
        assert!(!state.expanded);
        assert_eq!(res_lock, ACTION_LOCK);

        state.expanded = true;
        assert_eq!(on_action_click(&mut state, 99), -1);
        assert!(!state.expanded);
    }

    #[test]
    fn saves_loads_and_recovers_corrupt_config() {
        let mut path = std::env::temp_dir();
        path.push(format!("edgetouch_test_{}.cfg", std::process::id()));
        let _ = fs::remove_file(&path);

        let cfg = Config::from_raw(0, 80, 60);
        assert!(save_config_file(&path, cfg));
        assert_eq!(load_config_file(&path), cfg);

        fs::write(&path, "side=garbage\ny_percent=999\nbroken_line\n").unwrap();
        let recovered = load_config_file(&path);
        assert_eq!(recovered.side, SIDE_RIGHT);
        assert_eq!(recovered.y_percent, 95);
        assert_eq!(recovered.opacity_percent, 45);

        let _ = fs::remove_file(&path);
    }
}
