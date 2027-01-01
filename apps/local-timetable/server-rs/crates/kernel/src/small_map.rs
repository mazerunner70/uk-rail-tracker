//! Fixed-capacity, stack-allocated sorted map for fast bounded `kani` proofs.
//!
//! Zero heap allocations, zero `RawVec` reallocation, zero raw-pointer B-tree
//! node splitting. Production, unit tests, and `proptest` continue to use
//! `alloc::collections::BTreeMap` via `StoreMap<K, V>`.

use core::cmp::Ordering;

pub const KANI_MAP_CAP: usize = 2;

#[derive(Debug)]
pub struct SmallMap<K, V, const CAP: usize = KANI_MAP_CAP> {
    items: [Option<(K, V)>; CAP],
    len: usize,
}

impl<K: PartialEq, V: PartialEq, const CAP: usize> PartialEq for SmallMap<K, V, CAP> {
    fn eq(&self, other: &Self) -> bool {
        if self.len != other.len {
            return false;
        }
        let mut i = 0;
        while i < self.len {
            if self.items[i] != other.items[i] {
                return false;
            }
            i += 1;
        }
        true
    }
}

impl<K: Eq, V: Eq, const CAP: usize> Eq for SmallMap<K, V, CAP> {}

impl<K: Clone, V: Clone, const CAP: usize> Clone for SmallMap<K, V, CAP> {
    fn clone(&self) -> Self {
        let mut items = [const { None }; CAP];
        let mut i = 0;
        while i < self.len {
            items[i] = self.items[i].clone();
            i += 1;
        }
        Self {
            items,
            len: self.len,
        }
    }
}

impl<K, V, const CAP: usize> Default for SmallMap<K, V, CAP> {
    fn default() -> Self {
        Self::new()
    }
}

impl<K, V, const CAP: usize> SmallMap<K, V, CAP> {
    pub const fn new() -> Self {
        Self {
            items: [const { None }; CAP],
            len: 0,
        }
    }

    pub const fn len(&self) -> usize {
        self.len
    }

    pub const fn is_empty(&self) -> bool {
        self.len == 0
    }

    pub fn clear(&mut self) {
        for slot in &mut self.items[..self.len] {
            *slot = None;
        }
        self.len = 0;
    }

    pub fn iter(&self) -> SmallMapIter<'_, K, V, CAP> {
        SmallMapIter {
            items: &self.items,
            idx: 0,
            len: self.len,
        }
    }

    pub fn values(&self) -> impl Iterator<Item = &V> {
        self.iter().map(|(_, v)| v)
    }

    pub fn retain<F>(&mut self, mut f: F)
    where
        F: FnMut(&K, &mut V) -> bool,
    {
        let mut write = 0;
        let orig_len = self.len;
        for read in 0..orig_len {
            if let Some((k, mut v)) = self.items[read].take() {
                if f(&k, &mut v) {
                    self.items[write] = Some((k, v));
                    write += 1;
                }
            }
        }
        self.len = write;
    }
}

impl<K: Ord, V, const CAP: usize> SmallMap<K, V, CAP> {
    fn find_pos(&self, key: &K) -> Result<usize, usize> {
        for idx in 0..self.len {
            if let Some((k, _)) = &self.items[idx] {
                match k.cmp(key) {
                    Ordering::Equal => return Ok(idx),
                    Ordering::Greater => return Err(idx),
                    Ordering::Less => {}
                }
            }
        }
        Err(self.len)
    }

    pub fn contains_key(&self, key: &K) -> bool {
        self.find_pos(key).is_ok()
    }

    pub fn get(&self, key: &K) -> Option<&V> {
        match self.find_pos(key) {
            Ok(idx) => self.items[idx].as_ref().map(|(_, v)| v),
            Err(_) => None,
        }
    }

    pub fn get_mut(&mut self, key: &K) -> Option<&mut V> {
        match self.find_pos(key) {
            Ok(idx) => self.items[idx].as_mut().map(|(_, v)| v),
            Err(_) => None,
        }
    }

    pub fn insert(&mut self, key: K, value: V) -> Option<V> {
        match self.find_pos(&key) {
            Ok(idx) => {
                let slot = self.items[idx].as_mut()?;
                Some(core::mem::replace(&mut slot.1, value))
            }
            Err(idx) => {
                assert!(self.len < CAP, "SmallMap capacity exceeded in kani harness");
                let mut i = self.len;
                while i > idx {
                    self.items[i] = self.items[i - 1].take();
                    i -= 1;
                }
                self.items[idx] = Some((key, value));
                self.len += 1;
                None
            }
        }
    }

    pub fn remove(&mut self, key: &K) -> Option<V> {
        let idx = self.find_pos(key).ok()?;
        let removed = self.items[idx].take().map(|(_, v)| v);
        let mut i = idx;
        while i + 1 < self.len {
            self.items[i] = self.items[i + 1].take();
            i += 1;
        }
        self.len -= 1;
        removed
    }

    pub fn entry(&mut self, key: K) -> Entry<'_, K, V, CAP> {
        match self.find_pos(&key) {
            Ok(idx) => Entry::Occupied(OccupiedEntry { map: self, idx }),
            Err(idx) => Entry::Vacant(VacantEntry {
                map: self,
                idx,
                key,
            }),
        }
    }
}

pub struct SmallMapIter<'a, K, V, const CAP: usize> {
    items: &'a [Option<(K, V)>; CAP],
    idx: usize,
    len: usize,
}

impl<'a, K, V, const CAP: usize> Iterator for SmallMapIter<'a, K, V, CAP> {
    type Item = (&'a K, &'a V);

    fn next(&mut self) -> Option<Self::Item> {
        if self.idx >= self.len {
            return None;
        }
        let item = self.items[self.idx].as_ref().map(|(k, v)| (k, v));
        self.idx += 1;
        item
    }
}

impl<'a, K, V, const CAP: usize> IntoIterator for &'a SmallMap<K, V, CAP> {
    type Item = (&'a K, &'a V);
    type IntoIter = SmallMapIter<'a, K, V, CAP>;

    fn into_iter(self) -> Self::IntoIter {
        self.iter()
    }
}

pub enum Entry<'a, K, V, const CAP: usize> {
    Occupied(OccupiedEntry<'a, K, V, CAP>),
    Vacant(VacantEntry<'a, K, V, CAP>),
}

impl<'a, K: Ord, V, const CAP: usize> Entry<'a, K, V, CAP> {
    pub fn or_insert_with<F: FnOnce() -> V>(self, default: F) -> &'a mut V {
        match self {
            Entry::Occupied(e) => &mut e.map.items[e.idx].as_mut().unwrap().1,
            Entry::Vacant(e) => {
                assert!(
                    e.map.len < CAP,
                    "SmallMap capacity exceeded in kani harness"
                );
                let mut i = e.map.len;
                while i > e.idx {
                    e.map.items[i] = e.map.items[i - 1].take();
                    i -= 1;
                }
                e.map.items[e.idx] = Some((e.key, default()));
                e.map.len += 1;
                &mut e.map.items[e.idx].as_mut().unwrap().1
            }
        }
    }
}

pub struct OccupiedEntry<'a, K, V, const CAP: usize> {
    map: &'a mut SmallMap<K, V, CAP>,
    idx: usize,
}

pub struct VacantEntry<'a, K, V, const CAP: usize> {
    map: &'a mut SmallMap<K, V, CAP>,
    idx: usize,
    key: K,
}
