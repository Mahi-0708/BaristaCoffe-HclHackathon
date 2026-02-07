import React, { useState, useEffect } from 'react';
import LoginPage from './components/LoginPage';
import SignupPage from './components/SignupPage';
import Dashboard from './components/Dashboard';
import StatisticsPage from './components/StatisticsPage';
import OAuthCallback from './components/OAuthCallback';

// ═══════════════════════════════════════════════════════════════════════════
// MAIN APP - Handles auth state + OAuth callback + Page Navigation
// ═══════════════════════════════════════════════════════════════════════════
function App() {
    const [user, setUser] = useState(null);
    const [page, setPage] = useState('login');
    const [currentView, setCurrentView] = useState('dashboard');

    useEffect(() => {
        // Check for OAuth callback
        if (window.location.pathname === '/oauth-callback' || window.location.search.includes('token=')) {
            return; // Let OAuthCallback handle it
        }

        const token = localStorage.getItem('token');
        const username = localStorage.getItem('username');

        if (token && username) {
            setUser({ token, username });
            setPage('dashboard');
        }
    }, []);

    const handleLogin = (userData) => {
        setUser(userData);
        setPage('dashboard');
    };

    const handleLogout = () => {
        localStorage.removeItem('token');
        localStorage.removeItem('username');
        setUser(null);
        setPage('login');
        setCurrentView('dashboard');
    };

    const handleOAuthSuccess = (userData) => {
        setUser(userData);
        setPage('dashboard');
    };

    // Render Logic
    if (window.location.search.includes('token=')) {
        return <OAuthCallback onSuccess={handleOAuthSuccess} />;
    }

    if (!user) {
        if (page === 'signup') {
            return <SignupPage onSignup={handleLogin} onSwitchToLogin={() => setPage('login')} />;
        }
        return <LoginPage onLogin={handleLogin} onSwitchToSignup={() => setPage('signup')} />;
    }

    if (currentView === 'stats') {
        return <StatisticsPage user={user} onBack={() => setCurrentView('dashboard')} />;
    }

    return (
        <Dashboard
            user={user}
            onLogout={handleLogout}
            onNavigateToStats={() => setCurrentView('stats')}
        />
    );
}

export default App;
