use crate::Result;
use std::{env, path::PathBuf};

/// Create and return the default settings directory.
///
/// If `MULLVAD_SETTINGS_DIR` is set, that path is returned instead, but no directory is created.
pub fn settings_dir() -> Result<PathBuf> {
    let path = get_settings_dir()?;
    crate::create_dir_if_not_exists(&path)?;
    Ok(path)
}

fn get_settings_dir() -> Result<PathBuf> {
    match env::var_os("MULLVAD_SETTINGS_DIR") {
        Some(path) => Ok(PathBuf::from(path)),
        None => get_default_settings_dir(),
    }
}

#[cfg(windows)]
pub fn get_default_settings_dir() -> Result<PathBuf> {
    Ok(crate::windows::get_system_service_appdata()
        .inspect_err(|error| {
            log::error!("Failed to obtain system app data path: {error}");
        })
        .map_err(crate::Error::FindDirError)?
        .join(crate::PRODUCT_NAME))
}

#[cfg(unix)]
pub fn get_default_settings_dir() -> Result<PathBuf> {
    let dir = PathBuf::from("/etc").join(crate::PRODUCT_NAME);
    Ok(dir)
}
