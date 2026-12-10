//! See <https://github.com/matklad/cargo-xtask/>.

mod flags;
mod runner_binaries;
mod util;

use xshell::Shell;

use crate::util::project_root;

fn main() -> anyhow::Result<()> {
    let flags = flags::Xtask::from_env_or_exit();
    let sh = Shell::new()?;
    sh.change_dir(project_root());

    match flags.subcommand {
        flags::XtaskCmd::RunnerBins(cmd) => cmd.run(&sh),
    }
}
