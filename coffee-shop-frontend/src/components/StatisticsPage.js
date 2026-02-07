import React, { useState, useEffect } from 'react';

// ═══════════════════════════════════════════════════════════════════════════
// STATISTICS PAGE - Barista Performance, Test Simulation, Complaints
// ═══════════════════════════════════════════════════════════════════════════
function StatisticsPage({ user, onBack }) {
    const [baristaStats, setBaristaStats] = useState([]);
    const [overallStats, setOverallStats] = useState({});
    const [simulationResults, setSimulationResults] = useState([]);
    const [runningSimulation, setRunningSimulation] = useState(false);
    const [complaints, setComplaints] = useState([]);
    const [complaintBarista, setComplaintBarista] = useState('Alice');
    const [complaintMessage, setComplaintMessage] = useState('');
    const [submittingComplaint, setSubmittingComplaint] = useState(false);
    const [userHistory, setUserHistory] = useState([]);

    const API_BASE = 'http://localhost:8080/api';

    // Fetch data on load
    useEffect(() => {
        fetchStats();
        fetchComplaints();
        fetchHistory();
    }, []);

    const fetchHistory = async () => {
        try {
            const res = await fetch(`${API_BASE}/stats/history?username=${encodeURIComponent(user.username)}`);
            if (res.ok) {
                setUserHistory(await res.json());
            }
        } catch (error) {
            console.error('Failed to fetch history:', error);
        }
    };

    const fetchStats = async () => {
        try {
            const [statsRes, baristaRes] = await Promise.all([
                fetch(`${API_BASE}/stats`),
                fetch(`${API_BASE}/stats/baristas`)
            ]);
            setOverallStats(await statsRes.json());
            setBaristaStats(await baristaRes.json());
        } catch (error) {
            console.error('Failed to fetch stats:', error);
        }
    };

    const fetchComplaints = async () => {
        try {
            const res = await fetch(`${API_BASE}/complaints`);
            setComplaints(await res.json());
        } catch (error) {
            console.error('Failed to fetch complaints:', error);
        }
    };

    const runSimulation = async () => {
        setRunningSimulation(true);
        try {
            const res = await fetch(`${API_BASE}/simulation/run?testCases=10`, { method: 'POST' });
            const data = await res.json();
            setSimulationResults(data);

            // AUTO-COMPLAINT LOGIC
            let highWaitDetected = false;
            for (const result of data) {
                if (result.avgWaitTime > 10) {
                    highWaitDetected = true;
                    await fetch(`${API_BASE}/complaints`, {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify({
                            baristaName: 'System',
                            username: 'Auto-Monitor',
                            message: `[AUTO] High Wait Time Alert: Test Case #${result.testCase} avg wait ${result.avgWaitTime}m > 10m.`
                        })
                    });
                }
            }

            if (highWaitDetected) {
                fetchComplaints(); // Refresh list to show new complaints
            }

        } catch (error) {
            console.error('Simulation failed:', error);
        } finally {
            setRunningSimulation(false);
        }
    };

    const submitComplaint = async (e) => {
        e.preventDefault();
        if (!complaintMessage.trim()) return;

        setSubmittingComplaint(true);
        try {
            await fetch(`${API_BASE}/complaints`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    baristaName: complaintBarista,
                    username: user.username,
                    message: complaintMessage
                })
            });
            setComplaintMessage('');
            fetchComplaints();
        } catch (error) {
            console.error('Failed to submit complaint:', error);
        } finally {
            setSubmittingComplaint(false);
        }
    };

    const formatDate = (timestamp) => {
        return new Date(timestamp).toLocaleString();
    };

    return (
        <div className="app">
            <header className="header">
                <h1>📊 Statistics & Analytics</h1>
                <p>Performance Metrics, Test Simulations & Complaints</p>
                <div className="user-info">
                    Welcome, <strong>{user.username}</strong>
                    <button onClick={onBack} className="btn btn-logout">← Back to Dashboard</button>
                </div>
            </header>

            {/* Overall Metrics */}
            <div className="stats-bar">
                <div className="stat-card">
                    <div className="value">{overallStats.completedCount || 0}</div>
                    <div className="label">Total Processed</div>
                </div>
                <div className="stat-card">
                    <div className="value">{overallStats.averageWaitMinutes || 0}m</div>
                    <div className="label">Overall Avg Wait</div>
                </div>
                <div className="stat-card">
                    <div className="value">{overallStats.queueSize || 0}</div>
                    <div className="label">In Queue</div>
                </div>
                <div className="stat-card">
                    <div className="value">{overallStats.timeoutCount || 0}</div>
                    <div className="label">Total Timeouts</div>
                </div>
            </div>

            <div className="stats-layout">
                {/* Barista Performance */}
                <div className="section">
                    <h2><span className="icon">👨‍🍳</span> Barista Performance</h2>
                    <table className="stats-table">
                        <thead>
                            <tr>
                                <th>Barista</th>
                                <th>Completed</th>
                                <th>Avg Time</th>
                                <th>Workload</th>
                                <th>Timeouts</th>
                                <th>Ratio</th>
                            </tr>
                        </thead>
                        <tbody>
                            {baristaStats.map((b) => (
                                <tr key={b.id}>
                                    <td><strong>{b.name}</strong></td>
                                    <td>{b.ordersCompleted}</td>
                                    <td>{b.avgTimePerOrder}m</td>
                                    <td>{b.totalWorkloadMinutes}m</td>
                                    <td>{b.timeouts}</td>
                                    <td style={{ color: b.workloadRatio > 1.2 ? '#ff6b6b' : b.workloadRatio < 0.8 ? '#4ecdc4' : '#fff' }}>
                                        {b.workloadRatio}x
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>

                </div>

                {/* User History */}
                <div className="section">
                    <h2><span className="icon">📜</span> Your Order History</h2>
                    <table className="stats-table">
                        <thead>
                            <tr>
                                <th>Item</th>
                                <th>Count</th>
                                <th>Total Spent</th>
                            </tr>
                        </thead>
                        <tbody>
                            {userHistory.length === 0 ? (
                                <tr><td colSpan="3" style={{ textAlign: 'center', color: '#94a3b8' }}>No history found</td></tr>
                            ) : (
                                userHistory.map((item, idx) => (
                                    <tr key={idx}>
                                        <td><strong>{item.drinkName}</strong></td>
                                        <td>{item.count}</td>
                                        <td>₹{item.totalSpent}</td>
                                    </tr>
                                ))
                            )}
                        </tbody>
                        <tfoot>
                            <tr>
                                <td colSpan="2" style={{ textAlign: 'right', fontWeight: 'bold' }}>Total:</td>
                                <td style={{ color: '#10b981', fontWeight: 'bold' }}>
                                    ₹{userHistory.reduce((sum, item) => sum + item.totalSpent, 0)}
                                </td>
                            </tr>
                        </tfoot>
                    </table>
                </div>
            </div >

            <div className="stats-layout" style={{ marginTop: '2rem' }}>
                {/* Test Simulation */}
                <div className="section">
                    <h2><span className="icon">🧪</span> Test Simulation</h2>
                    <button
                        className="btn btn-primary"
                        onClick={runSimulation}
                        disabled={runningSimulation}
                        style={{ marginBottom: '15px' }}
                    >
                        {runningSimulation ? 'Running...' : '▶ Run 10 Test Cases'}
                    </button>

                    {simulationResults.length > 0 && (
                        <table className="stats-table simulation-table">
                            <thead>
                                <tr>
                                    <th>Test</th>
                                    <th>Orders</th>
                                    <th>Avg Wait</th>
                                    <th>Alice</th>
                                    <th>Bob</th>
                                    <th>Charlie</th>
                                    <th>Timeouts</th>
                                </tr>
                            </thead>
                            <tbody>
                                {simulationResults.map((r) => (
                                    <tr key={r.testCase}>
                                        <td>#{r.testCase}</td>
                                        <td>{r.totalOrders}</td>
                                        <td>{r.avgWaitTime}m</td>
                                        <td>{r.b1Orders}</td>
                                        <td>{r.b2Orders}</td>
                                        <td>{r.b3Orders}</td>
                                        <td style={{ color: r.timeouts > 0 ? '#ff6b6b' : '#4ecdc4' }}>{r.timeouts}</td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    )}
                </div>

                {/* Complaints */}
                <div className="section">
                    <h2><span className="icon">📝</span> Raise Complaint</h2>
                    <form onSubmit={submitComplaint} className="complaint-form">
                        <div className="form-group">
                            <label>Select Barista</label>
                            <select
                                value={complaintBarista}
                                onChange={(e) => setComplaintBarista(e.target.value)}
                            >
                                <option value="Alice">Alice</option>
                                <option value="Bob">Bob</option>
                                <option value="Charlie">Charlie</option>
                            </select>
                        </div>
                        <div className="form-group">
                            <label>Complaint Message</label>
                            <textarea
                                value={complaintMessage}
                                onChange={(e) => setComplaintMessage(e.target.value)}
                                placeholder="Describe your complaint..."
                                rows={3}
                                required
                            />
                        </div>
                        <button type="submit" className="btn btn-primary" disabled={submittingComplaint}>
                            {submittingComplaint ? 'Submitting...' : 'Submit Complaint'}
                        </button>
                    </form>

                    {complaints.length > 0 && (
                        <div style={{ marginTop: '20px' }}>
                            <h3 style={{ fontSize: '1rem', marginBottom: '10px' }}>Recent Complaints</h3>
                            <div className="complaints-list">
                                {complaints.slice(0, 10).map((c) => (
                                    <div key={c.id} className="complaint-item">
                                        <div className="complaint-header">
                                            <strong>{c.baristaName}</strong>
                                            <span className="complaint-date">{formatDate(c.createdAt)}</span>
                                        </div>
                                        <div className="complaint-message">{c.message}</div>
                                        <div className="complaint-user">— {c.username}</div>
                                    </div>
                                ))}
                            </div>
                        </div>
                    )}
                </div>
            </div>
        </div >
    );
}

export default StatisticsPage;
