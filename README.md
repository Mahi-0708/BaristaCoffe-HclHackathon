# BaristaCoffe-HclHackathon
# Coffee Shop Barista Dilemma - Solution

[![GitHub](https://img.shields.io/badge/GitHub-Repository-blue?logo=github)](https://github.com/Mahi-0708/BaristaCoffe-HclHackathon)

A simple, efficient order scheduling system using a Dynamic Priority Queue to minimize customer wait times and balance barista workload.



## 📁 Project Structure

```
HCL Hackathon/
├── coffee-shop-backend/     # Java Spring Boot API
│   └── src/main/java/com/coffeeshop/scheduler/
│       ├── controller/      # REST API endpoints
│       ├── model/           # Data models (Order, Barista, User)
│       ├── repository/      # JPA Data repositories
│       └── service/         # Business logic (Scheduling algorithm)
│
├── coffee-shop-frontend/    # React Dashboard
│   └── src/
│       ├── components/      # UI Components (Dashboard, Statistics, Auth)
│       └── App.js           # Root component
│
└── docker-compose.yml       # Docker Orchestration
```

## 🚀 Quick Start

### Docker (Recommended)
You can run the entire stack (Frontend, Backend, MySQL) using Docker Compose:

```bash
docker-compose up
```
- **Frontend**: `http://localhost:3000`
- **Backend API**: `http://localhost:8080`
- **MySQL**: `localhost:3307`

### Manual Start
#### Backend (Spring Boot)
```bash
cd coffee-shop-backend
./mvnw spring-boot:run
```

#### Frontend (React)
```bash
cd coffee-shop-frontend
npm install && npm start
```

## 🧠 Scheduling Algorithm

The system uses a **Dynamic Priority Queue** based on the following formula:

```
Priority = (WaitTime × 5) + (10 - PrepTime) + EmergencyBoost + SkipBonus
```

| Factor | Description | Rule |
|--------|-------------|------|
| **Wait Time** | Prioritizes long-waiting customers | `waitMinutes × 5` |
| **Prep Time** | Short orders get higher priority | `10 - prepMinutes` (max score 10) |
| **Emergency** | Ensures no customer waits > 10 min | `+50` if wait > 8 min |
| **Skip Bonus**| Compensates for being skipped by baristas | `+10` per skip after 3 |

## 📡 API Documentation

### 🔐 Authentication
| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/auth/signup` | Create a new user account |
| POST | `/api/auth/login` | Login and receive authentication token |

### ☕ Order Management
| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/orders` | Submit a new coffee order |
| GET | `/api/orders` | Get current queue (sorted by priority) |
| GET | `/api/orders/{id}` | Get specific order info |
| POST | `/api/recalculate` | Manually trigger priority update |

### 🧑‍🍳 Barista management
| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/baristas` | List all baristas and their status |
| POST | `/api/baristas/{id}/complete` | Mark current order as completed |

### 📊 Statistics & Feedback
| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/stats` | General system performance stats |
| GET | `/api/stats/baristas` | Detailed performance per barista |
| GET | `/api/stats/history` | User-specific order history |
| GET | `/api/alerts` | Get list of wait-time alerts |
| POST | `/api/complaints` | Submit customer feedback |
| GET | `/api/complaints` | View all feedback |

## ✨ Key Features
- ✅ **Dynamic Priority**: Real-time queue re-ranking.
- ✅ **Guaranteed Service**: No customer waits > 10 minutes.
- ✅ **Barista Balancing**: Smart load distribution.
- ✅ **Full Containerization**: One-command deployment with Docker.
- ✅ **Real-time Analytics**: Live statistics dashboard.

---
Built for the **HCL Hackathon**.
