//! Pasting settings only where they change something: the engine records a history step for every photo it is given, and
//! that step takes the place of the ones a user could still return to.

use lightcraft_engine::Session;
use lightcraft_engine::catalog::PhotoId;
use lightcraft_engine::develop::{SettingsGroup, apply_partial, extract_groups};
use serde_json::{Map, Value};

/// Those of `ids` that `develop.paste` with these parameters would change; `None` for a paste the engine refuses.
pub(crate) fn changed_by_paste(session: &Session, ids: &[u64], params: &Map<String, Value>) -> Option<Vec<u64>> {
    let copied = session.clipboard.as_ref()?;
    let groups = match params.get("groups") {
        None | Some(Value::Null) => None,
        Some(named) => Some(serde_json::from_value::<Vec<SettingsGroup>>(named.clone()).ok()?),
    };
    let changes = |id: &u64| {
        session.develop_of(PhotoId(*id)).is_none_or(|now| {
            let pasted = apply_partial(&now, copied, 1.0);
            match &groups {
                None => pasted != *now,
                Some(groups) => extract_groups(&pasted, groups) != extract_groups(&now, groups),
            }
        })
    };
    Some(ids.iter().copied().filter(changes).collect())
}
