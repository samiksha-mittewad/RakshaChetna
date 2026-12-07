# RakshaChetna - AI/ML Intelligence Engine

## Overview

RakshaChetna is a context-aware women's safety system
designed to assess potential risk using multimodal
sensor data and machine learning.

## Objectives

- Human activity recognition
- Automatic fall detection
- Voice emotion and distress analysis
- Heart rate estimation
- Physiological stress detection
- Multimodal feature fusion
- Context-aware risk classification
- Continuous risk reassessment
- Adaptive monitoring and emergency response

## Datasets

| Dataset | Purpose |
|---------|---------|
| UCI HAR | Human activity recognition |
| SisFall | Fall detection |
| RAVDESS | Voice emotion recognition |
| PPG-DaLiA | Heart rate estimation |
| WESAD | Physiological stress detection |

## Proposed Architecture

Sensor Data
    -> Preprocessing
    -> Individual ML Models
    -> Feature Fusion
    -> Random Forest Risk Classifier
    -> Continuous Risk Assessment
    -> Adaptive Response Engine
    -> Backend API

## Risk Classification

- LOW
- MEDIUM
- HIGH
- CRITICAL

## Technology Stack

- Python 3.12
- NumPy
- Pandas
- SciPy
- Scikit-learn
- PyTorch
- Hugging Face Transformers
- Librosa
- NeuroKit2
- FastAPI
- Jupyter Notebook
- Pytest

## Environment Setup

Create a Python 3.12 virtual environment and install:

    python -m pip install -r ai_ml/requirements.txt

Exact installed versions are recorded in
requirements-lock.txt.

## Development Branch

ai-ml

## Project Status

- Repository setup: Completed
- Python environment setup: Completed
- Dependency installation: Completed
- Library verification: Completed
- Dataset collection: Pending
- Data preprocessing: Pending
- Individual model training: Pending
- Multimodal fusion: Pending
- Risk classifier training: Pending
- Backend integration: Pending
- End-to-end validation: Pending

## Limitations

The system is a research prototype, not a validated
emergency protection or medical diagnostic system.

The selected datasets contain different participants
and recording conditions. They are not synchronized
multimodal safety recordings.

Risk classification requires scenario-based development
and further real-world validation.

## Data Privacy

Raw datasets, trained model binaries, credentials,
and sensitive sensor recordings must not be committed
to the repository.

## Project

RakshaChetna - AI-Powered Context-Aware Women's Safety
System.
