const Webpack = require('webpack');
const path = require('path');

const sassLoader = {
  loader: 'sass-loader',
  options: {
    sassOptions: {
      // o SCSS do projeto e do bootstrap 3 ainda usa @import e divisão com "/"
      silenceDeprecations: ['import', 'global-builtin', 'slash-div', 'color-functions', 'if-function'],
    },
  },
};

module.exports = {
  context: __dirname,
  mode: 'development',

  devtool: 'eval-cheap-module-source-map',
  entry: ['./favicon.ico', './index.html', './app.js'],
  output: {
    path: path.join(__dirname, 'dist'),
    filename: 'bundle.js',
    publicPath: '/',
    pathinfo: true,
    clean: true,
  },

  devServer: {
    port: 8081,
    compress: true,
    historyApiFallback: {
      disableDotRule: true,
    },
    proxy: [{
      context: ['/plataforma-for'],
      target: process.env.BACKEND || 'http://localhost:8080',
      secure: false,
    }],
  },

  resolve: {
    extensions: ['.js', '.jsx', '.json', '.scss', '.css'],
    alias: {
      '@': path.resolve(__dirname, 'jsx'),
      'forpdi': __dirname,
      'jquery.ui.widget': './vendor/jquery.ui.widget.js',
      'jquery-ui/ui/widget': './vendor/jquery.ui.widget.js',
    },
  },

  plugins: [
    new Webpack.DefinePlugin({
      PRODUCTION: JSON.stringify(false),
    }),
    new Webpack.ProvidePlugin({
      $: 'jquery',
      jQuery: 'jquery',
    }),
  ],

  module: {
    rules: [
      {
        test: /\.(js|jsx)$/,
        exclude: /node_modules/,
        use: ['babel-loader'],
      }, {
        test: /theme-[a-z]+\.scss$/,
        type: 'asset/resource',
        generator: { filename: '[name].css' },
        use: ['postcss-loader', sassLoader],
      }, {
        test: /_[a-z\-]+\.scss$/,
        use: ['style-loader', 'css-loader', 'postcss-loader', sassLoader],
      }, {
        test: /\.pdf$/,
        type: 'asset/resource',
        generator: { filename: 'documents/[name][ext]' },
      }, {
        test: /\.css$/,
        use: ['style-loader', 'css-loader', 'postcss-loader'],
      }, {
        test: /\.(html|ico)$/,
        type: 'asset/resource',
        generator: { filename: '[name][ext]' },
      }, {
        test: /\.(jpg|jpeg|png|svg|gif)(\?v=[0-9].[0-9].[0-9])?$/,
        type: 'asset/resource',
        generator: { filename: 'images/[name][ext]' },
      }, {
        test: /\.(woff|woff2|ttf|eot)(\?v=[0-9].[0-9].[0-9])?$/,
        type: 'asset/resource',
        generator: { filename: 'fonts/[name][ext]' },
      },
    ],
  },

};
