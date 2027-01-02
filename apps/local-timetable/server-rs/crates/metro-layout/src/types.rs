//! JSON input/output shapes matching `apps/local-timetable/server/layout/metro_layout.py`.

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct LayoutInput {
    #[serde(default)]
    pub nodes: Vec<InputNode>,
    #[serde(default)]
    pub edges: Vec<InputEdge>,
    #[serde(default)]
    pub lines: Vec<InputLineHop>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InputNode {
    pub crs: String,
    pub x: f64,
    pub y: f64,
    #[serde(default)]
    pub rank: i64,
    #[serde(default)]
    pub lane: i64,
    /// Optional TOC code(s) for allow-list filtering (e.g. `["LM"]`).
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub tocs: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InputEdge {
    pub from: String,
    pub to: String,
    /// Optional TOC code(s) for allow-list filtering.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub tocs: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InputLineHop {
    pub linename: String,
    pub from: String,
    pub to: String,
    /// Optional TOC code for allow-list filtering.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub toc: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct LayoutOutput {
    pub stations: Vec<OutputStation>,
    pub edges: Vec<OutputEdge>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct OutputStation {
    pub crs: String,
    pub x: f64,
    pub y: f64,
    pub rank: i64,
    pub lane: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct OutputEdge {
    pub from: String,
    pub to: String,
}
