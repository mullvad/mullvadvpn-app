use std::path::Path;

use xshell::{Shell, cmd};

use crate::flags;
use crate::util::target_dir;

impl flags::RunnerBins {
    pub fn run(self, sh: &Shell) -> anyhow::Result<()> {
        build_test_runner_binaries(sh, self.output)
    }
}

/// - out_path: An optional output path (folder) where the produced binaries are moved.
fn build_test_runner_binaries<P>(sh: &Shell, out_path: Option<P>) -> anyhow::Result<()>
where
    P: AsRef<Path>,
{
    let target = "x86_64-unknown-linux-gnu";
    let target_dir = target_dir(sh)?;
    for binary in ["test-runner", "connection-checker"] {
        cmd!(sh, "cargo build --release --target {target} --bin {binary}").run()?;
        if let Some(ref path) = out_path {
            // copy binares from CARGO_TARGET_DIR to the desired output location
            let bin_path = target_dir.join(target).join("release").join(binary);
            sh.copy_file(bin_path, path)?;
        }
    }
    Ok(())
}
